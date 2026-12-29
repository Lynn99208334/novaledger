package com.example.novaledger.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 取得來源 IP。只用 {@code getRemoteAddr()}，不讀 X-Forwarded-For（客戶端可任意偽造）。
 * 部署在反向代理後面時，由 {@code server.forward-headers-strategy=native} 讓 Tomcat
 * 只信任內部代理，把真實來源寫進 remoteAddr。
 */
public final class ClientIpResolver {

    private ClientIpResolver() {
    }

    public static String resolve(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
