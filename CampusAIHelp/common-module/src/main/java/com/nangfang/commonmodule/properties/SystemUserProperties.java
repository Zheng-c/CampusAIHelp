package com.nangfang.commonmodule.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "system.user")
public class SystemUserProperties {
    /**
     * 用户重置，默认密码（已经加密的密文）
     */
    private String resetDefaultPwd;
}
