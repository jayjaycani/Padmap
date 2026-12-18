package com.padmap;

import com.padmap.ICursorCallback;

interface IMapperService {
    void destroy() = 16777114; // Shizuku dùng mã này để tắt service

    String start(String configJson) = 1;
    void stop() = 2;
    String getLog() = 3;
    String listDevices() = 4;
    void setCallback(ICursorCallback cb) = 5;
    /** "running" = đang map, "waiting" = mất tay cầm, đang chờ kết nối lại, "stopped" = đã dừng. */
    String status() = 6;
    /** Giá trị cần trái vài giây gần nhất (CSV). */
    String trace() = 7;
    /** Đá AI: "start <json>" / "stop" / "status" / "sample fx fy" / "hide <tên>" / "show". */
    String auto(String cmd) = 8;
}
