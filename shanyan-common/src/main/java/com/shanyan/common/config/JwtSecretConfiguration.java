package com.shanyan.common.config;

import com.shanyan.common.utils.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JwtSecretConfiguration {

    public JwtSecretConfiguration(@Value("${SHANYAN_JWT_SECRET}") String secret) {
        JwtUtil.configureSecret(secret);
    }
}
