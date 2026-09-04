package com.hmdp.utils;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

@Component
public class RedisIdWorker {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private static final long BEGIN_TIMESTAMP = 1640995200L;

    private static final int COUNT_BITS = 32;

    public long nextId(String keyPrefix){
        LocalDateTime now = LocalDateTime.now();
        long nowSeconds = now.toEpochSecond(ZoneOffset.UTC);
        long timestamp = nowSeconds - BEGIN_TIMESTAMP;

        String data = now.format(DateTimeFormatter.ofPattern("yyyy:MM:dd"));
        //返回的是自增的值.对应Redis的incr运算，返回自增后的value值，但是前提是value一定要是String类型的数字
        long cont = stringRedisTemplate.opsForValue().increment("icr:"+keyPrefix+":"+data);

        //拼接返回
        return timestamp << COUNT_BITS | cont;
    }







}
