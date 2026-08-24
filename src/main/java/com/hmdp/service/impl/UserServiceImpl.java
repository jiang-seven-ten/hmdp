package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RegexUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpSession;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.hmdp.utils.RedisConstants;

import static com.hmdp.utils.RedisConstants.*;
import static com.hmdp.utils.SystemConstants.USER_NICK_NAME_PREFIX;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;


    @Override
    public Result sendCode(String phone, HttpSession session) {
//        session实现
//        /*这里的HttpSession对象由Spring MVC自动传入,前端请求中有Session的话，就直接注入，没有的话
//        Tomcat会自动创建新的Session，并生成新的ID,再将Session注入给形参中,后端返回数据时，自动Set-cookie=新ID
//        */
//
//
//        if(RegexUtils.isPhoneInvalid(phone)){
//            return Result.fail("手机号格式无效");
//        }
//
//        String code = RandomUtil.randomNumbers(6);
//
//        //存code和phone到session，为了校验
//        session.setAttribute("code",code);
//        session.setAttribute("phone",phone);
//
//        log.debug("发送验证码{}",code);
//
//        return Result.ok();

        if(RegexUtils.isPhoneInvalid(phone)){
            return Result.fail("手机号格式无效");
        }

        String code = RandomUtil.randomNumbers(6);

        //将code保存至redis中
        stringRedisTemplate.opsForValue().set(LOGIN_CODE_KEY+phone, code,LOGIN_CODE_TTL, TimeUnit.MINUTES);

        log.debug("发送验证码{}",code);

        return Result.ok();
    }


    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
//        session 实现
//        String phone = loginForm.getPhone();
//        String code = loginForm.getCode();
//        Object cachecode = session.getAttribute("code");
//        Object cachephone = session.getAttribute("phone");
//
//        //先看手机号是否合法
//        if(RegexUtils.isPhoneInvalid(phone)){
//            return Result.fail("手机号格式无效");
//        }
//
//        //再看登入的手机号码与接收验证码的手机号是否一致
//        if(cachephone ==null || !cachephone.toString().equals(phone)){
//            return Result.fail("接受验证码与登入的手机号码不一致");
//        }
//
//        //看验证码是否一致
//        if(cachecode == null || !cachecode.toString().equals(code)){
//            return Result.fail("验证码错误");
//        }
//
//        //移除
//        session.removeAttribute("code");
//        session.removeAttribute("phone");
//
//        //查数据库中是否有该用户，最后将用户存入session
//        User user = lambdaQuery()
//                .eq(User::getPhone, phone)
//                .one();
//
//        //如果数据库中没有该用户则创建
//        if(user==null) {
//            user = createUserWithPhone(phone);
//        }
//
//        //将用户信息存入session
//        session.setAttribute("user", BeanUtil.copyProperties(user, UserDTO.class));
//
//        return Result.ok();

        String phone = loginForm.getPhone();
        String code = loginForm.getCode();
        String redisCode = stringRedisTemplate.opsForValue().get(LOGIN_CODE_KEY+phone);

        //先看手机号是否合法
        if(RegexUtils.isPhoneInvalid(phone)){
            return Result.fail("手机号格式无效");
        }

        //看验证码是否一致
        if(redisCode == null || !redisCode.equals(code)){
            return Result.fail("验证码错误");
        }

        //查数据库中是否有该用户，最后将用户存入redis
        User user = lambdaQuery()
                .eq(User::getPhone, phone)
                .one();

        //如果数据库中没有该用户则创建
        if(user==null) {
            user = createUserWithPhone(phone);
        }

        //将用户信息存入redis

        //1.设置redis中的key,UUID生成token
        String token = UUID.randomUUID().toString();
        String tokenKey = LOGIN_USER_KEY+token;

        //2.将userDTO转为Map，方便存储value。将DTO类型转化为Map类型
        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO,
                new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fielName,fielValue)->fielValue.toString()));

        //3.存入Redis,并设置有效期
        stringRedisTemplate.opsForHash().putAll(tokenKey, userMap);
        stringRedisTemplate.expire(tokenKey,LOGIN_USER_TTL, TimeUnit.MINUTES);

        //4.将token返回给浏览器
        return Result.ok(token);
    }


    private User createUserWithPhone(String phone) {
        User user = User.builder()
                .phone(phone)
                .nickName(USER_NICK_NAME_PREFIX+RandomUtil.randomString(6))
                .build();
        save(user);
        return user;
    }
}
