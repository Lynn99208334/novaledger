package com.example.novaledger.integration;

import com.example.novaledger.auth.entity.User;
import com.example.novaledger.auth.jwt.JwtTokenProvider;
import com.example.novaledger.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReportSnapshotAuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;

    @Test
    void should_return_403_when_non_admin_triggers_snapshot() throws Exception {
        User user = userRepository.findAll().stream()
                .filter(u -> !Boolean.TRUE.equals(u.getSystemAdmin())).findFirst().orElseThrow();
        String token = jwtTokenProvider.generateAccessToken(user.getId(), user.getUsername(), 1L,
                List.of("ROLE_USER"), JwtTokenProvider.passwordVersion(user.getPassword()));

        mockMvc.perform(post("/api/report/snapshot/trigger").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }
}
