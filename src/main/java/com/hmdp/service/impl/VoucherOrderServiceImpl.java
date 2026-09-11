package com.hmdp.service.impl;

import com.hmdp.dto.Result;
import com.hmdp.entity.SeckillVoucher;
import com.hmdp.entity.Voucher;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.service.IVoucherService;
import com.hmdp.utils.RedisIdWorker;
import com.hmdp.utils.SimpleRedisLock;
import com.hmdp.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.AopContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static cn.hutool.core.util.DesensitizedUtil.userId;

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
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

    @Autowired
    private ISeckillVoucherService seckillVoucherService;
    @Autowired
    private RedisIdWorker redisIdWorker;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private RedissonClient redissonClient;

    @Override
    public Result seckillVoucher(Long voucherId) {
        SeckillVoucher seckillVoucher = seckillVoucherService.getById(voucherId);
        if(seckillVoucher.getBeginTime().isAfter(LocalDateTime.now())){
            return Result.fail("活动尚未开始");
        }
        if(LocalDateTime.now().isAfter(seckillVoucher.getEndTime())){
            return Result.fail("活动已结束，优惠券时间过期");
        }
        if(seckillVoucher.getStock()<1){
            return Result.fail("库存不足");
        }

/*
        Long userId = UserHolder.getUser().getId();
        //synchronized(obj) 锁的是对象实例的监视器（monitor），判断依据是对象引用（地址）是否相同
        //toString底层是new 出来一个对象，多次请求就会new出来值相同但是地址不一样的对象，这是不同的锁，上锁会失效
        //intern()函数会**把当前堆上这个 String 对象的引用，存入字符串池**，然后返回该引用。
        synchronized (userId.toString().intern()) {

            log.info("用户{}正在下单", userId);
            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();

            //这里事务会失效，因为调用的是createVoucherOrder方法，拿到的是它的对象本身，而不是代理对象
            //而事务想生效靠的是代理对象实现的，所以这里需要调用代理对象的createVoucherOrder方法
            return proxy.createVoucherOrder(voucherId);
        }

 **/

/*
        Long userId = UserHolder.getUser().getId();
        SimpleRedisLock lock = new SimpleRedisLock("order:"+userId,stringRedisTemplate);
        boolean success = lock.tryLock(1200);
        log.info("用户{}获取锁{}", userId, success);
        if(!success){
            return Result.fail("请勿重复下单");
        }

        try {
            log.info("用户{}正在下单", userId);
            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
            return proxy.createVoucherOrder(voucherId);
        }
        catch (Exception e) {
            return Result.fail("不允许重复下单");
        }
        finally {
            lock.unLock();
        }
**/

        Long userId = UserHolder.getUser().getId();

        RLock lock = redissonClient.getLock("lock:order:" + userId);
        boolean success = lock.tryLock();

        log.info("用户{}获取锁{}", userId, success);
        if(!success){
            return Result.fail("请勿重复下单");
        }

        try {
            log.info("用户{}正在下单，执行下单函数", userId);
            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
            return proxy.createVoucherOrder(voucherId);
        }
        catch (Exception e) {
            return Result.fail("不允许重复下单");
        }
        finally {
            //lock.unLock();
            lock.unlock();
        }
    }


    @Transactional
    @Override
    public Result createVoucherOrder(Long voucherId) {
        //解决单个用户多次请求，导致库存多减问题
        //mp默认多个条件连写就是and关系，但是与and(wp-wp{}不一样)
        Long count = this.lambdaQuery()
                .eq(VoucherOrder::getUserId, UserHolder.getUser().getId())
                .eq(VoucherOrder::getVoucherId, voucherId)
                .count();
        if (count >= 1) {
            log.info("用户已购买过该优惠券");
            return Result.fail("用户已购买过该优惠券");
        }

        //操作数据库，并判断是否更新成功
        boolean b = seckillVoucherService.lambdaUpdate().setSql("stock = stock - 1")
                .eq(SeckillVoucher::getVoucherId, voucherId)
                //.eq(SeckillVoucher::getStock, seckillVoucher.getStock())
                //这里判断库存是否大于0，解决多用户并发运行时，把库存多扣除问题
                .gt(SeckillVoucher::getStock, 0)
                .update();

        if (!b) {
            return Result.fail("库存不足,更新库存失败");
        }

        VoucherOrder voucherOrder = VoucherOrder.builder()
                //使用nextId生成全局唯一id
                .id(redisIdWorker.nextId("order"))
                .userId(UserHolder.getUser().getId())
                .voucherId(voucherId)
                .build();
        //保存订单
        save(voucherOrder);

        return Result.ok(voucherOrder.getId());
    }
}
