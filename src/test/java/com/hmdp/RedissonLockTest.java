package com.hmdp;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;

@SpringBootTest
@Slf4j
public class RedissonLockTest {



    //这里一定要是Resource,不可一世Autowired，为什么，9.12解决



    //@Resource(name = "redissonClient")
    @Autowired()
    @Qualifier("redissonClient")
    private RedissonClient redissonClient;
    //@Resource(name = "redissonClient_2")
    @Autowired
    @Qualifier("redissonClient_2")
    private RedissonClient redissonClient_2;
    //@Resource(name = "redissonClient_3")
    @Autowired
    @Qualifier("redissonClient_3")
    private RedissonClient redissonClient_3;


    private RLock lock;


    @BeforeEach
    void setup(){
        RLock lock1 = redissonClient.getLock("lock1");
        RLock lock2 = redissonClient_2.getLock("lock2");
        RLock lock3 = redissonClient_3.getLock("lock3");

        log.info("获取锁（连一起的）");
        lock = redissonClient.getMultiLock(lock1,lock2,lock3);
    }


    /**
     * 方法1获取一次锁
     */
    @Test
    void method1() {
        boolean isLock = lock.tryLock();
        if (!isLock) {
            log.error("获取锁失败，1");
            return;
        }
        try{
            log.info("获取锁成功.....1");
            method2();
            log.info("开始执行业务......1");
        }finally {
            log.info("释放锁....1");
            lock.unlock();
        }
    }

    /**
     * 方法二再获取一次锁
     */
    void method2() {
        boolean isLock = lock.tryLock();
        if (!isLock) {
            log.error("获取锁失败, 2");
            return;
        }
        try {
            log.info("获取锁成功，2");
        } finally {
            log.info("释放锁，2");
            lock.unlock();
        }
    }
}
