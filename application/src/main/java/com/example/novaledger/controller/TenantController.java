package com.example.novaledger.controller;

import com.example.novaledger.auth.jwt.JwtAuthenticationFilter;
import com.example.novaledger.auth.jwt.JwtTokenProvider;
import com.example.novaledger.auth.repository.UserRepository;
import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.common.response.ApiResponse;
import com.example.novaledger.common.security.AuthenticatedUserPrincipal;
import com.example.novaledger.dto.tenant.TenantResponse;
import com.example.novaledger.dto.tenant.TenantSwitchRequest;
import com.example.novaledger.service.TenantSwitchService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.WebUtils;

import java.util.List;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {

    private final TenantSwitchService tenantSwitchService;
    private final UserRepository userRepository;

    private final JwtTokenProvider jwtTokenProvider;
    private final boolean cookieSecure;

    public TenantController(TenantSwitchService tenantSwitchService,
                            UserRepository userRepository,
                            JwtTokenProvider jwtTokenProvider,
                            @Value("${app.cookie.secure:false}") boolean cookieSecure) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.cookieSecure = cookieSecure;
        this.tenantSwitchService = tenantSwitchService;
        this.userRepository = userRepository;
    }

    @GetMapping("/my")
    public ResponseEntity<ApiResponse<List<TenantResponse>>> findMyTenants() {
        List<TenantResponse> response = tenantSwitchService.findMyTenants();
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

//    @GetMapping("/my")
//    public ResponseEntity<ApiResponse<List<TenantResponse>>> findMyTenants(Authentication authentication,
//                                                                           HttpSession session) {
//        Long userId = getCurrentUserId(authentication);
//        List<TenantResponse> response = tenantSwitchService.findMyTenants(userId, session);
//        return ResponseEntity.ok(ApiResponse.ok(response));
//    }

    @PostMapping("/switch")
    public ResponseEntity<ApiResponse<TenantResponse>> switchTenant(@RequestBody TenantSwitchRequest request,
                                                                    Authentication authentication,
                                                                    HttpSession session,
                                                                    HttpServletRequest httpRequest,
                                                                    HttpServletResponse httpResponse) {
        Long userId = getCurrentUserId(authentication);
        TenantResponse response = tenantSwitchService.switchTenant(userId, request.getTenantId(), session);
        reissueAccessTokenCookie(httpRequest, httpResponse, response.getTenantId());
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    /** 目前帳本以 JWT 為準，所以切換要重發 Cookie；用 Authorization header 的呼叫端不受影響。 */
    private void reissueAccessTokenCookie(HttpServletRequest request, HttpServletResponse response, Long tenantId) {
        Cookie cookie = WebUtils.getCookie(request, JwtAuthenticationFilter.ACCESS_TOKEN_COOKIE);
        if (cookie == null || request.getHeader("Authorization") != null) {
            return;
        }
        String token = jwtTokenProvider.reissueWithTenant(cookie.getValue(), tenantId);
        JwtAuthenticationFilter.addAccessTokenCookie(response, token,
                (int) jwtTokenProvider.getRemainingSeconds(token), cookieSecure);
    }

    private Long getCurrentUserId(Authentication authentication) {
        if (authentication == null || authentication.getPrincipal() == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "尚未登入");
        }

        AuthenticatedUserPrincipal principal = (AuthenticatedUserPrincipal) authentication.getPrincipal();
        return principal.getUserId();
    }
}