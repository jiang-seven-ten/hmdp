package com.hmdp.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

import static com.hmdp.utils.RedisConstants.CACHE_SHOPTYPE_KEY;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {

    @Autowired
    private StringRedisTemplate stringredistemplate;

    @Override
    public Result queryWithCache() {

        String key = CACHE_SHOPTYPE_KEY+"list";

        //1.先去redis查
        String shopTypeJson = stringredistemplate.opsForValue().get(key);

        //2.有了直接返回
        if (StrUtil.isNotBlank(shopTypeJson) ){
            List<ShopType> shopTypeList = JSONUtil.toList(shopTypeJson, ShopType.class);
            return Result.ok(shopTypeList);
        }

        //3.没有去数据库查
        List<ShopType> shopTypeList = lambdaQuery().orderByAsc(ShopType::getSort).list();
        if(shopTypeList==null || shopTypeList.isEmpty()){
            return Result.fail("没有找到对应的数据");
        }

        stringredistemplate.opsForValue().set(key,JSONUtil.toJsonStr(shopTypeList));

        return Result.ok(shopTypeList);
    }
}
