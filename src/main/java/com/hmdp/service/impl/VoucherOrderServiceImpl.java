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
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.concurrent.*;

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

    private static final DefaultRedisScript<Long> SECKILL_SCRIPT;
    static {
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        //配返回值
        SECKILL_SCRIPT.setResultType(Long.class);
    }




//    @Override
//    public Result seckillVoucher(Long voucherId) {
//        SeckillVoucher seckillVoucher = seckillVoucherService.getById(voucherId);
//        if(seckillVoucher.getBeginTime().isAfter(LocalDateTime.now())){
//            return Result.fail("活动尚未开始");
//        }
//        if(LocalDateTime.now().isAfter(seckillVoucher.getEndTime())){
//            return Result.fail("活动已结束，优惠券时间过期");
//        }
//        if(seckillVoucher.getStock()<1){
//            return Result.fail("库存不足");
//        }
//
///*
//        Long userId = UserHolder.getUser().getId();
//        //synchronized(obj) 锁的是对象实例的监视器（monitor），判断依据是对象引用（地址）是否相同
//        //toString底层是new 出来一个对象，多次请求就会new出来值相同但是地址不一样的对象，这是不同的锁，上锁会失效
//        //intern()函数会**把当前堆上这个 String 对象的引用，存入字符串池**，然后返回该引用。
//        synchronized (userId.toString().intern()) {
//
//            log.info("用户{}正在下单", userId);
//            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
//
//            //这里事务会失效，因为调用的是createVoucherOrder方法，拿到的是它的对象本身，而不是代理对象
//            //而事务想生效靠的是代理对象实现的，所以这里需要调用代理对象的createVoucherOrder方法
//            return proxy.createVoucherOrder(voucherId);
//        }
//
// **/
//
///*
//        Long userId = UserHolder.getUser().getId();
//        SimpleRedisLock lock = new SimpleRedisLock("order:"+userId,stringRedisTemplate);
//        boolean success = lock.tryLock(1200);
//        log.info("用户{}获取锁{}", userId, success);
//        if(!success){
//            return Result.fail("请勿重复下单");
//        }
//
//        try {
//            log.info("用户{}正在下单", userId);
//            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
//            return proxy.createVoucherOrder(voucherId);
//        }
//        catch (Exception e) {
//            return Result.fail("不允许重复下单");
//        }
//        finally {
//            lock.unLock();
//        }
//**/
//
//        Long userId = UserHolder.getUser().getId();
//
//        RLock lock = redissonClient.getLock("lock:order:" + userId);
//        boolean success = lock.tryLock();
//
//        log.info("用户{}获取锁{}", userId, success);
//        if(!success){
//            return Result.fail("请勿重复下单");
//        }
//
//        try {
//            log.info("用户{}正在下单，执行下单函数", userId);
//            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
//            return proxy.createVoucherOrder(voucherId);
//        }
//        catch (Exception e) {
//            return Result.fail("不允许重复下单");
//        }
//        finally {
//            //lock.unLock();
//            lock.unlock();
//        }
//    }




    private IVoucherOrderService proxy ;
    //阻塞队列
    private BlockingQueue<VoucherOrder> orderTasks = new ArrayBlockingQueue<>(1024 * 1024);

    //线程池
    private static final ExecutorService seckill_order_executor = Executors.newSingleThreadExecutor();
    //当前类初始化完就执行
    @PostConstruct
    private void init() {
        seckill_order_executor.submit(new VoucherOrderHandler());
    }



    //线程任务
    private class VoucherOrderHandler implements Runnable{
        @Override
        public void run() {
            while (true) {
                try {
                    //获取订单信息
                    VoucherOrder voucherOrder = orderTasks.take();
                    //创建订单
                    handleVoucherOrder(voucherOrder);
                } catch (InterruptedException e) {
                    log.error("处理订单异常", e);
                    return;
                }
            }
        }
    }

    private void handleVoucherOrder(VoucherOrder voucherOrder) {

            RLock lock = redissonClient.getLock("lock:order:" + voucherOrder.getUserId());
            boolean success = lock.tryLock();

            log.info("用户{}获取锁{}", voucherOrder.getUserId(), success);
            if(!success){
                log.info("请勿重复下单");
                return ;
            }

            try {
                log.info("用户{}正在下单，执行下单函数", voucherOrder.getUserId());

                proxy.createVoucherOrder(voucherOrder);
            }
            catch (Exception e) {
                log.info("不允许重复下单");
                return ;
            }
            finally {
                //lock.unLock();
                lock.unlock();
            }
    }


    @Override
    public Result seckillVoucher(Long voucherId) {
    String userId = UserHolder.getUser().getId().toString();

    Long result = stringRedisTemplate.execute(SECKILL_SCRIPT,
            Collections.emptyList(),
            voucherId.toString(), userId);

    int r = result.intValue();
    if (r != 0) {
        return Result.fail( r==1?"库存不足":"用户已购买过" );
    }

    long orderId = redisIdWorker.nextId("order");


    //获取订单信息
    VoucherOrder voucherOrder = VoucherOrder.builder()
            //使用nextId生成全局唯一id
            .id(orderId)
            .userId(Long.valueOf(userId))
            .voucherId(voucherId)
            .build();
    //获取代理对象
    proxy = (IVoucherOrderService) AopContext.currentProxy();
    //加入消息队列
    orderTasks.add(voucherOrder);

    return Result.ok(orderId);
}



/*    @Transactional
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
*/

    @Transactional
    @Override
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        //解决单个用户多次请求，导致库存多减问题
        //mp默认多个条件连写就是and关系，但是与and(wp-wp{}不一样)
        Long count = this.lambdaQuery()
                .eq(VoucherOrder::getUserId, voucherOrder.getUserId())
                .eq(VoucherOrder::getVoucherId, voucherOrder.getVoucherId())
                .count();
        if (count >= 1) {
            log.info("用户已购买过该优惠券");
            return ;
        }

        //操作数据库，并判断是否更新成功
        boolean b = seckillVoucherService.lambdaUpdate().setSql("stock = stock - 1")
                .eq(SeckillVoucher::getVoucherId, voucherOrder.getVoucherId())
                //.eq(SeckillVoucher::getStock, seckillVoucher.getStock())
                //这里判断库存是否大于0，解决多用户并发运行时，把库存多扣除问题
                .gt(SeckillVoucher::getStock, 0)
                .update();

        if (!b) {
            log.info("库存不足,更新库存失败");
            return ;
        }

        //保存订单
        save(voucherOrder);
    }
}
