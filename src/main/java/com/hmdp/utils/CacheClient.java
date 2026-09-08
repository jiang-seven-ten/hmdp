package com.hmdp.utils;


import cn.hutool.core.lang.func.Func;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static com.hmdp.utils.RedisConstants.*;

@Slf4j
@Component
public class CacheClient {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    public static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);


    public void set(String key, Object value, Long time, TimeUnit unit){
        String jsonStr = JSONUtil.toJsonStr(value);
        stringRedisTemplate.opsForValue().set(key, jsonStr, time, unit);
    }


    public void setWithLogicExpire(String key,Object value,Long time,TimeUnit unit){
        RedisData redisData = RedisData.builder()
                .data(value)
                .expireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)))
                .build();

        String jsonStr = JSONUtil.toJsonStr(redisData);

        stringRedisTemplate.opsForValue().set(key,jsonStr);

    }


    public <R,ID> R getPathThrough(
            String keyPrefix , Class<R> type, ID id , Function<ID,R> dbFallback,Long time,TimeUnit unit){
        log.info("查询店铺信息... 缓存穿透");
        String key = keyPrefix+id;

        String json = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isNotBlank(json)){
            return JSONUtil.toBean(json,type);
        }
        if(json!=null){
            return null;
        }

        R r = dbFallback.apply(id);

        if(r == null){
            stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
            return null;
        }

        this.set(key,r,time,unit);

        return r;
    }


    //我们需要接收一个函数，由调用者传递，拿到这个对象之后，使用.apply(T)进行调用即可
    public <R,ID> R queryWithLogicExpire(
            ID id , Class<R> type , String keyPrefix , Function<ID,R> dbFallback , Long time , TimeUnit unit) {

        log.info("查询店铺信息...缓存击穿 逻辑过期");
        String key = keyPrefix+id;
        String lockKey= LOCK_SHOP_KEY+id;

        String json = stringRedisTemplate.opsForValue().get(key);
        if(StrUtil.isBlank(json)){
            R shopByData = dbFallback.apply(id);

            if( shopByData == null ){
                log.info("id是错的,数据库找不到店铺信息");
                return null;
            }
            return null;
        }

        RedisData redisData= JSONUtil.toBean(json,RedisData.class);
        //因为储存的是object,而我们需要返回什么是要调用者指定的，所以需要传入type参数
        R r = JSONUtil.toBean((JSONObject) redisData.getData(), type);
        LocalDateTime expireTime = redisData.getExpireTime();

        //判断是否过期。缓存未过期，直接返回
        if(expireTime.isAfter(LocalDateTime.now())){
            return r;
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
                    //返回type类型,看形参传什么
                    r = JSONUtil.toBean((JSONObject)lastRedisData.getData(),type);
                    return r;
                }
            }

            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    //重建
                    //先查数据库，拿到数据
                    R r1 = dbFallback.apply(id);
                    if(r1!=null) {
                        //不为null,再写入redis
                        this.setWithLogicExpire(key, r1, time, unit);
                    }else{
                        log.warn("缓存重建跳过：数据库查无数据, id = {}", id);
                        return;
                    }
                } catch (Exception e) {
                    log.error("缓存重建失败", e);
                    throw new RuntimeException(e);
                } finally {
                    unLock(lockKey);
                }
            });
        }

        return r;
    }


    public boolean tryLock(String key){
        //相当于setNx命令
        Boolean b = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", LOCK_SHOP_TTL, TimeUnit.SECONDS);
        //防止 null 自动拆箱抛 NullPointerException，
        // setIfAbsent 返回的是包装类型 Boolean，而不是基本类型 boolean，但我们返回的数据是boolean
        //自动拆箱（Boolean → boolean）。如果 b 是 null，拆箱瞬间就会抛 NPE
        return BooleanUtil.isTrue(b);
    }

    public void unLock(String key){
        stringRedisTemplate.delete(key);
    }


}
