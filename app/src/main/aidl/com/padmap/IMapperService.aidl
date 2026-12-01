package com.padmap;

interface IMapperService {
    void destroy() = 16777114; // Shizuku dùng mã này để tắt service

    String start(String configJson) = 1;
    void stop() = 2;
    String getLog() = 3;
    String listDevices() = 4;
}
