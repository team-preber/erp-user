package com.preber.erpuser;

import org.springframework.boot.SpringApplication;

public class TestErpUserApplication {

    public static void main(String[] args) {
        SpringApplication.from(ErpUserApplication::main).with(TestcontainersConfiguration.class).run(args);
    }

}
