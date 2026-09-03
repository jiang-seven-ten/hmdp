package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.CacheClient;
import com.hmdp.utils.GetRandomTtl;
import com.hmdp.utils.RedisData;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletResponse;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private CacheClient cacheClient;

    public static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    @Override
    public Result queryById(Long id) {
        //缓存穿透-使用互斥锁
        //return queryByIdWithMutex(id);

        //缓存击穿-使用逻辑过期
        //Shop shop = queryWithLogicExpire(id);

        //Shop shop = cacheClient.getPathThrough(CACHE_SHOP_KEY,Shop.class,id,this::getById,CACHE_SHOP_TTL,TimeUnit.MINUTES);

        //传递函数时，使用方法引用这种方式，注意，我们传递的函数本质上也是对象，一个Function对象
        Shop shop = cacheClient.queryWithLogicExpire(id,Shop.class,CACHE_SHOP_KEY,this::getById,CACHE_SHOP_TTL,TimeUnit.MINUTES);

        if(shop == null) {
            return Result.fail("(shop==null)店铺不存在");
        }
        return Result.ok(shop);
    }


    @Override
    @Transactional
    //解决数据库与缓存数据不一致问题，使用双写
    public Result update(Shop shop) {
        log.info("更新店铺信息...");

        Long id = shop.getId();
        if(id==null){
            return Result.fail("店铺id不能为空");
        }

        String key = CACHE_SHOP_KEY+id;

        boolean b = updateById(shop);
        if(!b){
            return Result.fail("更新失败");
        }
        b = stringRedisTemplate.delete(key);
        if(!b){
            return Result.fail("删除缓存失败");
        }
        return Result.ok();
    }



/**
    //缓存击穿-使用互斥锁
    public Shop queryByIdWithMutex(Long id) {
        log.info("查询店铺信息... 缓存击穿 互斥锁");
        String key = CACHE_SHOP_KEY+id;
        String lockKey = LOCK_SHOP_KEY + id;
        Shop shop = null;

        //从缓存拿到数据之后，进行校验，将缓存有数据，和缓存数据为空字符串这两种情况返回。只有result==null时，代码才会继续执行
        //从result对象中getErrorMsg或者getData要去看Result源码，弄清楚逻辑
        Result result = getShopFromCache(key);
        if(result!=null){
            if(result.getErrorMsg() == null){
                shop = (Shop) result.getData();
                return shop;
            }
            return null;
        }


        try {
            boolean b = tryLock(lockKey);

            if(!b) {
                Thread.sleep(50);
                return queryByIdWithMutex(id);
            }

            //这里要双检。为什么要双检，我的理解是，当redis缓存失效，没有数据时，就要去查数据库，A线程拿到锁之后，去查数据库并写入缓存，然
            //  后释放锁。这时候同一时间的b线程拿到锁之后，直接去看缓存中是否有A线程写入的数据，如果有了，说明缓存这时候被命中了
            //  ，就直接返回即可
            result = getShopFromCache(key);
            if(result!=null){
                if(result.getErrorMsg() == null){
                    shop = (Shop) result.getData();
                    return shop;
                }
                return null;
            }

            shop = getById(id);
            if(shop==null){
                stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
                return null;
            }

            stringRedisTemplate.opsForValue().set( key , JSONUtil.toJsonStr(shop) );
            stringRedisTemplate.expire(key,CACHE_SHOP_TTL, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        } finally {
            unLock(lockKey);
        }

        return shop;
    }


    //缓存击穿-使用逻辑过期
    public Shop queryWithLogicExpire(Long id) {
        log.info("查询店铺信息...缓存击穿 逻辑过期");
        String key = CACHE_SHOP_KEY+id;
        String lockKey= LOCK_SHOP_KEY+id;
        Shop shop = null;

        String shopJson = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isBlank(shopJson)){
            Shop shopByData = getById(id);
            if( shopByData == null ){
                log.info("id是错的,数据库找不到店铺信息");
                return null;
                //return Result.fail("id是错的,数据库找不到店铺信息");
            }
            log.info("走到这里了11");
            return null;
        }

        RedisData redisData= JSONUtil.toBean(shopJson,RedisData.class);
        shop = JSONUtil.toBean((JSONObject) redisData.getData(), Shop.class);
        LocalDateTime expireTime = redisData.getExpireTime();

        //判断是否过期。缓存未过期，直接返回
        if(expireTime.isAfter(LocalDateTime.now())){
            return shop;
        }

        boolean b = tryLock(lockKey);
        if(b) {
            log.info("缓存重建中..............");
            String lastShopJson = stringRedisTemplate.opsForValue().get(key);
            if(StrUtil.isNotBlank(lastShopJson)){
                //缓存中数据不为空则说明重建成功(再看一下过期没)，将数据转为RedisData，然后取出data数据，返回即可
                RedisData lastRedisData = JSONUtil.toBean(lastShopJson, RedisData.class);

                if(lastRedisData.getExpireTime().isAfter(LocalDateTime.now())){
                    unLock(lockKey);
                    shop = JSONUtil.toBean((JSONObject)lastRedisData.getData(),Shop.class);
                    return shop;
                }
            }

            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    //缓存重建，按道理应该设置时间长一些，但是为了测试，先设置20秒
                    saveShopToCache(id, 20L);
                } catch (Exception e) {
                    log.error("缓存重建失败", e);
                    throw new RuntimeException(e);
                } finally {
                    unLock(lockKey);
                }
            });
        }

        return shop;
    }


    public void saveShopToCache ( Long id , Long expirSeconds ){
        String key = CACHE_SHOP_KEY+id;

        Shop shop = getById(id);

//        try {
//            Thread.sleep(200);
//        } catch (InterruptedException e) {
//            throw new RuntimeException(e);
//        }

        if(shop==null){
            log.info("id是错的,数据库找不到店铺信息");
            return;
        }
        RedisData redisData = RedisData.builder()
                .data(shop)
                .expireTime(LocalDateTime.now().plusSeconds(expirSeconds))
                .build();
        stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(redisData));
    }



    //缓存穿透
    public Shop queryWithPathThrough(Long id) {
        log.info("查询店铺信息... 缓存穿透");
        String key = CACHE_SHOP_KEY+id;
        Shop shop = null;

        Result result = getShopFromCache(key);
        //这里的result，分三种情况。1，redis中有数据并查询到了，返回的是Result.ok(),那么result不为null
        //2.redis中数据为空字符串，返回的是Result.fail("店铺不存在"),那么result不为null
        //3.redis中没有数据，返回的是null，那么result为null
        if(result!=null){
            if(result.getErrorMsg() == null){
                shop = (Shop) result.getData();
                return shop;
            }
            return null;
        }

        shop = getById(id);

        if(shop==null){
            stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
            return null;
        }

        stringRedisTemplate.opsForValue().set(key , JSONUtil.toJsonStr(shop));
        stringRedisTemplate.expire(key,CACHE_SHOP_TTL, TimeUnit.MINUTES);

        return shop;
    }



    //从缓存获取数据，如果是不是null则返回。
    public Result getShopFromCache(String key){
        String shopJson = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isNotBlank(shopJson)){
            return Result.ok(JSONUtil.toBean(shopJson,Shop.class));
        }
        if(shopJson!=null){
            return Result.fail("店铺不存在");
        }
        return null;
    }


    public boolean tryLock(String key){
        //相当于setNx命令
        Boolean b = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", LOCK_SHOP_TTL, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(b);
    }

    public void unLock(String key){
        stringRedisTemplate.delete(key);
    }

**/
}
