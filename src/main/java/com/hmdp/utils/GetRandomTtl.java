package com.hmdp.utils;

import cn.hutool.core.util.RandomUtil;

public class GetRandomTtl {

    public static Long getTime(Long baseTtlMinutes) {
        return baseTtlMinutes + RandomUtil.randomLong(1,10);
    }

}
