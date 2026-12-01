package com.bjfu.lincao;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 智慧林草系统 API 入口（模块化单体）。
 * 分层：controller -> service -> repository(mapper) -> MySQL，见 AGENTS.md §1。
 */
@SpringBootApplication
@MapperScan("com.bjfu.lincao.**.mapper")
public class LinCaoApplication {

    public static void main(String[] args) {
        SpringApplication.run(LinCaoApplication.class, args);
    }
}
