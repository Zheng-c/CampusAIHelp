package com.nangfang.commonmodule.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Component
public class JwtUtil {


//    private static final long expire = 86400000L;
//    private static final String secretStr = "abcdefghijklmnopqrstuvwxyz123456abcdefghijklmnopqrstuvwxyz123456";
//    private static final SecretKey secretKey = Keys.hmacShaKeyFor(secretStr.getBytes(StandardCharsets.UTF_8));

    private static Long expire;
    private static String secretStr;
    private static SecretKey secretKey;

    // 注入过期时间：实例setter，给static变量赋值
    @Value(value = "${jwt.expire}")
    public void setExpire(long expire) {
        JwtUtil.expire = expire;
    }

    // 注入密钥字符串
    @Value("${jwt.secret}")
    public void setSecretStr(String secretStr) {
        JwtUtil.secretStr = secretStr;
        // 在这里直接生成secretKey
        JwtUtil.secretKey = Keys.hmacShaKeyFor(secretStr.getBytes(StandardCharsets.UTF_8));
    }
//
//
//
//    @PostConstruct
//    public void init() {
//        // jjwt0.12.x 自动校验secret长度，不足32字节抛异常
//        secretKey = Keys.hmacShaKeyFor(secretStr.getBytes(StandardCharsets.UTF_8));
//    }

    /**
     * 生成token
     */
    public static String generateToken(Long userId, String username, String roleCode) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("username", username);
        claims.put("roleCode", roleCode);
        Date now = new Date();
        Date expireDate = new Date(now.getTime() + expire);
        return Jwts.builder()
                .setSubject(userId.toString())
                .addClaims(claims)
                .setIssuedAt(now)
                .setExpiration(expireDate)
                .signWith(secretKey)
                .compact();
    }

    /**
     * 解析token获取载荷Claims
     */
    public Claims getClaimsByToken(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public static Claims parseToken(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (ExpiredJwtException e) {
            throw new RuntimeException("token已过期，请重新登录");
        } catch (io.jsonwebtoken.security.SignatureException e) {
            throw new RuntimeException("token签名非法");
        } catch (MalformedJwtException e) {
            throw new RuntimeException("token格式错误");
        } catch (Exception e) {
            throw new RuntimeException("token解析失败");
        }
    }

    /**
     * 工具快捷方法：从claims获取用户id
     */
    public static Long getUserIdByClaims(Claims claims) {
        return Long.valueOf(claims.getSubject());
    }

    /**
     * 工具快捷方法：从claims获取角色编码
     */
    public static String getRoleCodeByClaims(Claims claims) {
        return claims.get("roleCode", String.class);
    }

    /**
     * 工具快捷方法：从claims获取用户名
     */
    public static String getUsernameByClaims(Claims claims) {
        return claims.get("username", String.class);
    }
}

