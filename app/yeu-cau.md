# Yêu cầu ứng dụng: Piano Learning App (kiểu Flowkey)

## 1. Tổng quan
Ứng dụng Android học piano, nhận tín hiệu từ đàn qua Bluetooth MIDI và kiểm tra người chơi bấm đúng hay sai.

## 2. Yêu cầu nền tảng

| # | Hạng mục | Mô tả |
|---|----------|-------|
| 1 | Ngôn ngữ | Kotlin |
| 2 | Kết nối MIDI | Nhận dữ liệu MIDI qua Bluetooth (BLE-MIDI) |
| 3 | Kiểm tra nốt | Kiểm tra bấm đúng hay sai; đúng thì chuyển sang nốt tiếp theo |
| 4 | Nhập sheet nhạc | Load sheet nhạc từ bên ngoài vào app |
| 5 | Giao diện | UI chủ đạo màu cam |

## 3. Tính năng chi tiết

### 3.1 Chế độ chơi
- **Wait mode:** app chờ người chơi bấm đúng nốt rồi mới đi tiếp.
- **Play mode:** sheet chạy theo tempo, chấm điểm theo độ đúng nhịp.

### 3.2 Bàn phím ảo
- Highlight phím cần bấm.
- Hiển thị phím người chơi vừa bấm:
  - Đúng: màu **xanh**
  - Sai: màu **đỏ**

### 3.3 Luyện tập
- **Chọn tay:** tay trái, tay phải hoặc cả hai, để luyện từng tay riêng.
- **Điều chỉnh tempo:** chọn trực tiếp bằng con số BPM (ví dụ 60, 80, 120), có thể kèm nút nhanh 50%, 75%, 100%.
  - Cách nhập: thanh trượt kèm nút +/− (chỉnh từng 1 hoặc 5 BPM), cho phép gõ số trực tiếp.
  - Giới hạn: 20 đến 240 BPM, hoặc theo tỉ lệ 25% đến 150% so với BPM gốc (ưu tiên giới hạn theo tỉ lệ).
  - Hiển thị cả hai giá trị, ví dụ "90 BPM (75%)".
  - Có nút reset về BPM gốc.
  - Nếu file không có thông tin tempo, dùng mặc định 120 BPM và cho người dùng tự sửa.
  - Bài đổi tempo giữa chừng: BPM hiển thị là BPM ở đầu bài, bên trong lưu theo tỉ lệ % để các đoạn tempo khác vẫn chạy đúng.
  - BPM gốc của bài lấy từ file nhạc (MusicXML hoặc MIDI).
  - Tỉ lệ tốc độ = `BPM đã chọn / BPM gốc`. Ví dụ bài gốc 120 BPM, chọn 90 BPM thì chạy ở 75%.
  - Thời lượng 1 phách (ms) = `60000 / BPM`.
  - Thời lượng 1 nốt (ms) = `60000 / BPM × số phách của nốt` (nốt đen = 1, nốt trắng = 2, nốt móc đơn = 0.5).
- **Loop đoạn:** chọn một số ô nhịp để lặp lại.

### 3.4 Quản lý kết nối MIDI
- Quét thiết bị BLE-MIDI.
- Tự động kết nối lại khi mất kết nối.
- Hiển thị trạng thái kết nối.

### 3.5 Định dạng sheet nhạc hỗ trợ

| Định dạng | Độ khó parse | Ghi chú |
|-----------|--------------|---------|
| MusicXML | Dễ | Ưu tiên hỗ trợ |
| MIDI (.mid) | Dễ | Ưu tiên hỗ trợ |
| PDF | Khó | Cần OMR, để giai đoạn sau |

### 3.6 Nhập sheet nhạc (load file)
- Người dùng chọn file từ điện thoại bằng trình chọn file của hệ thống (Storage Access Framework, `ActivityResultContracts.OpenDocument()`).
- Không cần xin quyền đọc bộ nhớ.
- Lọc loại file: `.mxl`, `.musicxml`, `.xml`, `.mid`/`.midi`.
- Đọc nội dung từ `Uri` bằng `contentResolver.openInputStream(uri)`.
- Copy file vào bộ nhớ riêng của app để lần sau mở lại vẫn được.
- File `.mxl` là file nén zip chứa MusicXML, cần giải nén trước khi parse.
- Báo lỗi rõ khi file hỏng hoặc sai định dạng.
