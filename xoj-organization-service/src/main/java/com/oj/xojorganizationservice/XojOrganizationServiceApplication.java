package com.oj.xojorganizationservice;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@SpringBootApplication
@MapperScan("com.oj.xojorganizationservice.mapper")
@EnableAspectJAutoProxy(proxyTargetClass = true, exposeProxy = true)
@ComponentScan(basePackages = {"com.oj"})
@EnableDiscoveryClient
@EnableFeignClients(basePackages = {"com.oj.xojserviceclient.service"})
public class XojOrganizationServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(XojOrganizationServiceApplication.class, args);
	}

}
