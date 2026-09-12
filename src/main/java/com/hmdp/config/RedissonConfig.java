package com.hmdp.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class RedissonConfig {

    //@Primary
    @Bean
    public RedissonClient redissonClient(){
        Config config = new Config();
        config.useSingleServer().
                setAddress("redis://127.0.0.1:6379")
                .setDatabase(2);
        //Redisson 和 Spring Data Redis 是两套完全独立的客户端配置，地址、密码、database 都要显式对齐，否则可能会导致无法连接.
        //比如 Spring Data Redis 配置的 database 为 2，而 Redisson 默认配置的 database 为 0，默认情况下是无法连接的。
        return Redisson.create(config);
    }


    @Bean
    public RedissonClient redissonClient_2(){
        Config config = new Config();
        config.useSingleServer().
                setAddress("redis://127.0.0.1:6380")
                .setDatabase(2);
        //Redisson 和 Spring Data Redis 是两套完全独立的客户端配置，地址、密码、database 都要显式对齐，否则可能会导致无法连接.
        //比如 Spring Data Redis 配置的 database 为 2，而 Redisson 默认配置的 database 为 0，默认情况下是无法连接的。
        return Redisson.create(config);
    }


    @Bean
    public RedissonClient redissonClient_3(){
        Config config = new Config();
        config.useSingleServer().
                setAddress("redis://127.0.0.1:6381")
                .setDatabase(2);
        //Redisson 和 Spring Data Redis 是两套完全独立的客户端配置，地址、密码、database 都要显式对齐，否则可能会导致无法连接.
        //比如 Spring Data Redis 配置的 database 为 2，而 Redisson 默认配置的 database 为 0，默认情况下是无法连接的。
        return Redisson.create(config);
    }
}
