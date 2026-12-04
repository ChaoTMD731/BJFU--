package com.bjfu.lincao.common;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 进程内单调递增 ID（41 位毫秒时间戳 << 20 | 计数），19 位数字，与既有 ID 同量级。
 * 单实例部署足够；多实例需换成数据库号段或真实雪花（本项目为课程设计，单实例）。
 */
public final class IdGen {

    private static final AtomicLong LAST = new AtomicLong(0);

    private IdGen() {
    }

    public static long next() {
        long now = System.currentTimeMillis() << 20;
        return LAST.updateAndGet(prev -> Math.max(prev + 1, now));
    }
}
