package com.nangfang.commonmodule.filter;

import com.nangfang.commonmodule.result.Result;
import com.nangfang.commonmodule.result.ResultCode;
import com.nangfang.commonmodule.security.JwtUtil;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.utils.RedisUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;
    private final RedisUtil redisUtil;

    public JwtAuthenticationFilter(JwtUtil jwtUtil,
                                   ObjectMapper objectMapper,
                                   RedisUtil redisUtil) {
        this.jwtUtil = jwtUtil;
        this.objectMapper = objectMapper;
        this.redisUtil = redisUtil;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        System.out.println("=== 进入 JWT 过滤器 ===");
        try {
            String uri = request.getRequestURI();
            boolean isUserChatApi = uri.startsWith("/api/user/chat/");
            // 【新增 2026-11-26】MCP 的 rag_search 允许匿名访问：检索是只读操作，不需要登录态。
            // 带了有效 token 仍会填充 SecurityContext（保持与其他接口一致），没带就按游客放行。
            boolean isAnonymousRagSearch = uri.equals("/api/user/ai-tools/rag-search");
            boolean isLoginRegister = uri.equals("/api/system/login") || uri.equals("/api/system/register");

            // ----------------【1】游客兼容分支：聊天、RAG 检索、登录注册接口 ----------------
            // 【修改 2026-11-26】原判断（注释保留）：
            // if (isUserChatApi || isLoginRegister) {
            if (isUserChatApi || isAnonymousRagSearch || isLoginRegister) {
                String authHeader = request.getHeader("Authorization");
                // ✅如果携带Bearer token：执行完整解析，填充SecurityContext
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    String token = authHeader.substring(7);
                    Claims claims = jwtUtil.getClaimsByToken(token);
                    Long userId = Long.parseLong(claims.getSubject());
                    String username = claims.get("username", String.class);
                    String roleCode = claims.get("roleCode", String.class);

                    // redis校验登录状态，防止登出后旧token可用
                    String redisKey = "campus:user:token:" + userId;
                    Object redisObj = redisUtil.get(redisKey);
                    if (redisObj != null && token.equals(redisObj.toString())) {
                        LoginUser loginUser = new LoginUser(userId, username, null, roleCode);
                        UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                                loginUser,
                                null,
                                loginUser.getAuthorities()
                        );
                        // 【新增 2026-11-26】把原始 JWT 挂到 details 上，供 MCP 工具透传给 Python 服务；
                        // 不解析、不写日志，只在内存里跟随 SecurityContext 传递
                        authToken.setDetails(token);
                        SecurityContextHolder.getContext().setAuthentication(authToken);
                    }
                }
                // ✅无论有没有token，直接放行；无token时SecurityContext为null，业务层识别游客
                filterChain.doFilter(request, response);
                return;
            }

            // ----------------【2】剩余接口（全部后台 /api/system/admin/**）强制校验token ----------------
            String authHeader = request.getHeader("Authorization");
            System.out.println("=== 请求头 Authorization: " + authHeader + " ===");
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                writeError(response, ResultCode.UNAUTHORIZED.getCode(), "未携带登录令牌，请登录");
                return;
            }
            String token = authHeader.substring(7);
            Claims claims = jwtUtil.getClaimsByToken(token);
            Long userId = Long.parseLong(claims.getSubject());
            String username = claims.get("username", String.class);
            String roleCode = claims.get("roleCode", String.class);

            String redisKey = "campus:user:token:" + userId;
            Object redisObj = redisUtil.get(redisKey);
            // 修复：先判null，避免NPE
            if (redisObj == null || !token.equals(redisObj.toString())) {
                writeError(response, ResultCode.UNAUTHORIZED.getCode(), "登录状态已失效，请重新登录");
                return;
            }

            LoginUser loginUser = new LoginUser(userId, username, null, roleCode);
            UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                    loginUser,
                    null,
                    loginUser.getAuthorities()
            );
            // 【新增 2026-11-26】同上：把原始 JWT 挂到 details，供 MCP 工具透传
            authToken.setDetails(token);
            SecurityContextHolder.getContext().setAuthentication(authToken);

            filterChain.doFilter(request, response);

        } catch (Exception e) {
            e.printStackTrace();
            writeError(response, ResultCode.UNAUTHORIZED.getCode(), "令牌无效或已过期");
        }
    }

    private void writeError(HttpServletResponse response, Integer code, String msg) throws IOException {
        response.setContentType("application/json;charset=utf-8");
        Result<?> result = Result.build(code, msg, null);
        response.getWriter().write(objectMapper.writeValueAsString(result));
    }
}
