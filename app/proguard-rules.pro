# Phần chạy nền được gọi bằng tên lớp từ dòng lệnh: app_process ... com.padmap.Server
-keep class com.padmap.Server { public static void main(java.lang.String[]); }
# Shizuku tạo dịch vụ bằng tên lớp
-keep class com.padmap.MapperService { public <init>(...); }
# Mã C gọi theo đúng tên
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
-keep class com.padmap.Evdev { *; }

# Thư viện dùng phản chiếu hoặc JNI
-keep class io.github.muntashirakon.** { *; }
-keep class org.conscrypt.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
-dontwarn org.openjsse.**
-dontwarn android.sun.**
-dontwarn sun.security.**

# Giữ số dòng để đọc được báo lỗi khách gửi (bảng đổi tên nằm trong kết quả build)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute PadMap
