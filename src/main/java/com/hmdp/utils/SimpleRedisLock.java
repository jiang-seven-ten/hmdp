package com.hmdp.utils;

import cn.hutool.core.util.BooleanUtil;
import lombok.Data;
import java.util.concurrent.TimeUnit;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

@Slf4j
@Data
public class SimpleRedisLock implements ILock{

    private String name;
    private StringRedisTemplate stringRedisTemplate;
    private static final String KEY_PREFIX = "lock:";

    public SimpleRedisLock(String name,StringRedisTemplate stringRedisTemplate){
        this.name=name;
        this.stringRedisTemplate=stringRedisTemplate;
    }



    @Override
    public boolean tryLock(long timeOutSec) {
        //获取当前线程id，作为value
        long threadId = Thread.currentThread().getId();
        String id = String.valueOf(threadId);
        log.info("当前线程id为{},{}",threadId,id);
        Boolean success = stringRedisTemplate.opsForValue().setIfAbsent(KEY_PREFIX+name,id,timeOutSec,TimeUnit.SECONDS);
        log.info("setnx成功或失败{}",success);
        return BooleanUtil.isTrue(success);
    }

    @Override
    public void unLock() {
        stringRedisTemplate.delete(KEY_PREFIX+name);
    }
}
