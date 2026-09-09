package com.hmdp.utils;

import cn.hutool.core.util.BooleanUtil;
import lombok.Data;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

@Slf4j
@Data
public class SimpleRedisLock implements ILock{

    private String name;
    private StringRedisTemplate stringRedisTemplate;
    private static final String KEY_PREFIX = "lock:";
    private static final String ID_PREFIX = UUID.randomUUID().toString().replace("-","")+"-";

    public SimpleRedisLock(String name,StringRedisTemplate stringRedisTemplate){
        this.name=name;
        this.stringRedisTemplate=stringRedisTemplate;
    }



    @Override
    public boolean tryLock(long timeOutSec) {
        //获取当前线程id，作为value
        long threadId = Thread.currentThread().getId();
        String id = ID_PREFIX + String.valueOf(threadId);
        log.info("当前线程id为{},{}",threadId,id);
        Boolean success = stringRedisTemplate.opsForValue().setIfAbsent(KEY_PREFIX+name,id,timeOutSec,TimeUnit.SECONDS);
        log.info("setnx成功或失败{}",success);
        return BooleanUtil.isTrue(success);
    }

    @Override
    public void unLock() {
        String id = ID_PREFIX+Thread.currentThread().getId();
        String redisId = stringRedisTemplate.opsForValue().get(KEY_PREFIX + name);
        if(id.equals(redisId)){
            stringRedisTemplate.delete(KEY_PREFIX+name);
        }

    }
}
