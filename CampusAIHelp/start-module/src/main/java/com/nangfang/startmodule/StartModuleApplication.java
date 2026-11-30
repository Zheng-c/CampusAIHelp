package com.nangfang.startmodule;

import com.nangfang.commonmodule.properties.SystemUserProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication(scanBasePackages = "com.nangfang")
@MapperScan({"com.nangfang.commonmodule.mapper",
        "com.nangfang.usermodule.mapper",
        "com.nangfang.adminmodule.mapper"})
@EnableCaching
@EnableConfigurationProperties(SystemUserProperties.class)
public class StartModuleApplication {

    public static void main(String[] args) {
        SpringApplication.run(StartModuleApplication.class, args);
    }

}
