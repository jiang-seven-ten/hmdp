package com.hmdp.service.impl;

import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.Result;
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

        session.setAttribute("code",code);

        log.debug("发送验证码{}",code);

        return Result.ok();
    }

    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        String phone = loginForm.getPhone();
        String code = loginForm.getCode();
        Object cachecode = session.getAttribute("code");

        if(RegexUtils.isPhoneInvalid(phone)){
            return Result.fail("手机号格式无效");
        }


        if(cachecode == null || !cachecode.toString().equals(code)){
            return Result.fail("验证码错误");
        }

        session.removeAttribute("code");

        User user = lambdaQuery()
                .eq(User::getPhone, phone)
                .one();

        if(user==null) {
            user = createUserWithPhone(phone);
        }

        session.setAttribute("user",user);

        return Result.ok();
    }

    private User createUserWithPhone(String phone) {
        User user = new User().builder()
                .phone(phone)
                .nickName(USER_NICK_NAME_PREFIX+RandomUtil.randomString(6))
                .build();
        save(user);
        return user;
    }
}
