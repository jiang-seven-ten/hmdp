package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.GetRandomTtl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletResponse;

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


    @Override
    public Result queryById(Long id) {
        return queryByIdWithMutex(id);
    }


    public Result queryByIdWithMutex(Long id) {
        log.info("查询店铺信息... 缓存击穿");
        String key = CACHE_SHOP_KEY+id;
        String lockKey = LOCK_SHOP_KEY + id;
        Shop shop = null;

        Result result = getShopFromCache(key);
        if(result!=null){
            return result;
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
                return result;
            }

            shop = getById(id);
            if(shop==null){
                stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
                return Result.fail("店铺不存在");
            }

            stringRedisTemplate.opsForValue().set( key , JSONUtil.toJsonStr(shop) );
            stringRedisTemplate.expire(key,CACHE_SHOP_TTL, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        } finally {
            unLock(lockKey);
        }

        return Result.ok(shop);
    }



    //缓存穿透
    public Result queryWithPathThrough(Long id) {
        log.info("查询店铺信息... 缓存穿透");
        String key = CACHE_SHOP_KEY+id;
        Shop shop = null;

        Result result = getShopFromCache(key);
        if(result!=null){
            return result;
        }

        shop = getById(id);

        if(shop==null){
            stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
            return Result.fail("店铺不存在");
        }

        stringRedisTemplate.opsForValue().set(key , JSONUtil.toJsonStr(shop));
        stringRedisTemplate.expire(key,CACHE_SHOP_TTL, TimeUnit.MINUTES);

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


}
