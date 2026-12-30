package com.example.novaledger.service;

import com.example.novaledger.auth.entity.User;
import com.example.novaledger.auth.jwt.JwtTokenProvider;
import com.example.novaledger.auth.repository.UserRepository;
import com.example.novaledger.common.exception.BusinessException;
import com.example.novaledger.common.exception.ErrorCode;
import com.example.novaledger.dto.LoginRequest;
import com.example.novaledger.ratelimit.LoginRateLimiter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceLoginTest {

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private LoginRateLimiter loginRateLimiter;
    @Mock private JwtTokenProvider jwtTokenProvider;
    @Mock private EmailService emailService;
    @Mock private com.example.novaledger.auth.repository.UserTenantRepository userTenantRepository;
    @Mock private com.example.novaledger.auth.repository.TenantRepository tenantRepository;
    @Mock private com.example.novaledger.auth.repository.RoleRepository roleRepository;
    @Mock private com.example.novaledger.common.tenant.AuthContext authContext;
    @Mock private com.example.novaledger.common.service.SystemConfigService systemConfigService;
    @Mock private com.example.novaledger.finance.audit.service.AuditLogService auditLogService;
    @Mock private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    @InjectMocks
    private AuthService authService;

    private LoginRequest request(String email) {
        LoginRequest r = new LoginRequest();
        r.setEmail(email);
        r.setPassword("whatever");
        return r;
    }

    @Test
    void should_return_same_error_code_when_email_not_found_or_password_wrong() {
        when(userRepository.findByEmail("none@x.com")).thenReturn(Optional.empty());
        User user = new User();
        user.setPassword("hash");
        when(userRepository.findByEmail("a@x.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(any(), any())).thenReturn(false);

        BusinessException notFound = catchThrowableOfType(BusinessException.class,
                () -> authService.login(request("none@x.com"), new MockHttpSession(), "1.1.1.1"));
        BusinessException wrongPwd = catchThrowableOfType(BusinessException.class,
                () -> authService.login(request("a@x.com"), new MockHttpSession(), "1.1.1.1"));

        assertThat(notFound.getErrorCode()).isEqualTo(ErrorCode.PASSWORD_INCORRECT);
        assertThat(wrongPwd.getErrorCode()).isEqualTo(ErrorCode.PASSWORD_INCORRECT);
        verify(loginRateLimiter, org.mockito.Mockito.times(2)).recordFailure("1.1.1.1");
    }
}
