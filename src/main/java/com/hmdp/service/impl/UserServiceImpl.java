package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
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
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpSession;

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

    @Override
    public Result sendCode(String phone, HttpSession session) {
        /*这里的HttpSession对象由Spring MVC自动传入,前端请求中有Session的话，就直接注入，没有的话
        Tomcat会自动创建新的Session，并生成新的ID,再将Session注入给形参中,后端返回数据时，自动Set-cookie=新ID
        */


        if(RegexUtils.isPhoneInvalid(phone)){
            return Result.fail("手机号格式无效");
        }

        String code = RandomUtil.randomNumbers(6);

        //存code和phone到session，为了校验
        session.setAttribute("code",code);
        session.setAttribute("phone",phone);

        log.debug("发送验证码{}",code);

        return Result.ok();
    }

    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        String phone = loginForm.getPhone();
        String code = loginForm.getCode();
        Object cachecode = session.getAttribute("code");
        Object cachephone = session.getAttribute("phone");

        //先看手机号是否合法
        if(RegexUtils.isPhoneInvalid(phone)){
            return Result.fail("手机号格式无效");
        }

        //再看登入的手机号码与接收验证码的手机号是否一致
        if(cachephone ==null || !cachephone.toString().equals(phone)){
            return Result.fail("接受验证码与登入的手机号码不一致");
        }

        //看验证码是否一致
        if(cachecode == null || !cachecode.toString().equals(code)){
            return Result.fail("验证码错误");
        }

        //移除
        session.removeAttribute("code");
        session.removeAttribute("phone");

        //查数据库中是否有该用户，最后将用户存入session
        User user = lambdaQuery()
                .eq(User::getPhone, phone)
                .one();

        //如果数据库中没有该用户则创建
        if(user==null) {
            user = createUserWithPhone(phone);
        }

        //将用户信息存入session
        session.setAttribute("user", BeanUtil.copyProperties(user, UserDTO.class));

        return Result.ok();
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
