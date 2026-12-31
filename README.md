# TreeFone Hud (Android App)

Ứng dụng Android tích hợp trực tiếp với **[https://treefone-hud.treefone.workers.dev/](https://treefone-hud.treefone.workers.dev/)**, giữ nguyên giao diện **Liquid Glass** (Teal / Emerald / Sky, Sáng/Tối tự đồng bộ theo web) và nâng cấp thêm thanh điều hướng nổi mượt hơn cùng các tính năng native trên điện thoại.

## Tải APK (GitHub Releases)

👉 **[Tải bản mới nhất tại đây](https://github.com/voilucrd-lab/treefone-hud-app/releases/latest)**

## Tính năng

- **Đồng bộ 100% với web Cloudflare**: Trang chủ, Script (sao chép 1 chạm), Minecraft (`Add-on`, `Shader`, `Resource Pack`, `Map`), Client game, Lịch sử 7 ngày, Thông báo, Tài khoản (Đăng nhập / Đăng ký OTP email / Google / Discord), trang Admin (quản lý thành viên, role, icon web, thêm/sửa/xoá mục).
- **Giao diện Liquid Glass nâng cấp**: Kính mờ mượt mà, hiệu ứng nền chuyển động nhẹ, splash screen, thanh điều hướng **floating glass pill** phía dưới khi đăng nhập, tự động đổi màu thanh trạng thái theo chế độ Sáng/Tối của web.
- **Giữ sáng màn hình** khi mở HUD hoặc chạy cửa sổ nổi.
- **Cửa sổ nổi (Floating HUD Bubble)**: Bong bóng kéo thả tự dính mép màn hình, chạm để mở bảng điều khiển nhanh (giữ sáng màn hình, nhảy nhanh vào Script / Minecraft / Client / Lịch sử, kiểm tra thông báo mới).
- **Thông báo nền**: Tự động kiểm tra thông báo mới từ `/api/notices` và gửi thông báo đẩy trên Android.
- **Tải & upload file trong app**: Hỗ trợ cookie phiên đăng nhập, tên file UTF-8, tải `.apk`, `.mcaddon`, `.mcpack`, `.mcworld`, `.zip`, `.jar` và chọn ảnh/tệp khi Admin đăng bài.
- **Tự động build APK trên GitHub Actions**: Mỗi lần push lên `main` hoặc gắn tag `v*` sẽ tự build và phát hành bản APK mới lên Releases.
