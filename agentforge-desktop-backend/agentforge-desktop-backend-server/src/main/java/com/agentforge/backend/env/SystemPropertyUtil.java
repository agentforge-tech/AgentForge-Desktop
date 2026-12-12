package com.agentforge.backend.env;

import lombok.extern.slf4j.Slf4j;

import java.io.File;

/**
 * @description  系统配置项变量
 * @author changlu
 * @date 2025/11/30 11:39
 */
@Slf4j
public class SystemPropertyUtil {

    /**
     * 设置系统配置路径
     *  user.dir
     *  user.dir.conf -> ${usr.dir}/conf
     */
    public static void setSystemUserDir() {
        String dir = System.getProperty("user.dir");
        String conf = String.format("%s/%s", dir, "conf");
        File file = new File(conf);
        if(!file.exists()) {
            dir = dir.substring(0, dir.lastIndexOf("/"));
            conf = String.format("%s/%s", dir, "conf");
            file = new File(conf);
            if(file.exists()) {
                System.setProperty("user.dir", dir);
            }
        }
        System.setProperty("user.dir.conf", System.getProperty("user.dir") + "/conf");
        log.info("Config path: {}", System.getProperty("user.dir.conf"));
    }

    public static String getSystemUserDir() {
        return System.getProperty("user.dir.conf");
    }

}
