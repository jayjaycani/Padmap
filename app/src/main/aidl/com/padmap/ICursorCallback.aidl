package com.padmap;

oneway interface ICursorCallback {
    void onCursor(boolean visible, float x, float y);
    /** Đổi layout (bấm D-pad, hoặc thao tác tự chuyển), và một lần lúc bắt đầu chạy. */
    void onLayout(String id, String name);
}
