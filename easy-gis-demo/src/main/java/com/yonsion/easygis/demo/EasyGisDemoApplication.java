package com.yonsion.easygis.demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * EasyGIS Spring Boot Web 示例与联调测试项目入口。
 * 启动后可访问 {@code http://localhost:8080/swagger-ui.html} 直接调试所有导入导出接口。
 */
@SpringBootApplication
public class EasyGisDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(EasyGisDemoApplication.class, args);
    }
}
