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
import com.hmdp.utils.UserHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static cn.hutool.core.util.DesensitizedUtil.userId;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

    @Autowired
    private ISeckillVoucherService seckillVoucherService;
    @Autowired
    private RedisIdWorker redisIdWorker;

    @Override
    @Transactional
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
        boolean b = seckillVoucherService.lambdaUpdate().setSql("stock = stock - 1")
                .eq(SeckillVoucher::getVoucherId, voucherId)
                //.eq(SeckillVoucher::getStock, seckillVoucher.getStock())
                .gt(SeckillVoucher::getStock,0)
                .update();

        if(!b){
            return Result.fail("库存不足,更新库存失败");
        }

        VoucherOrder voucherOrder = VoucherOrder.builder()
                        .id(redisIdWorker.nextId("order"))
                        .userId(UserHolder.getUser().getId())
                        .voucherId(voucherId)
                        .build();
        save(voucherOrder);

        return Result.ok(voucherOrder.getId());
    }
}
