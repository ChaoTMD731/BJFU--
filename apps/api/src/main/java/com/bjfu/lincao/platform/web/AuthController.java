package com.bjfu.lincao.platform.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.platform.dto.LoginRequest;
import com.bjfu.lincao.platform.dto.LoginResponse;
import com.bjfu.lincao.platform.service.AuthService;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** 登录：成功返回 JWT 与账号画像。失败统一 401，不区分"账号不存在"与"口令错误"。 */
    @PostMapping("/login")
    public LoginResponse login(@RequestBody LoginRequest request) {
        return authService.login(request);
    }

    /** 当前登录账号画像，用于前端刷新页面后恢复登录态。 */
    @GetMapping("/me")
    public LoginResponse.AccountProfile me() {
        return authService.me();
    }
}
