# Tính năng của Piano Cam

App Android học piano (bản 0.2.12, Android 8.0 trở lên). Tài liệu này ghi theo mã nguồn hiện tại. Phần xử lý trong `core` có unit test; giao diện **chưa được chạy thử trên máy thật hay emulator**.

## 1. Thư viện bài

- Nhập bài từ máy qua trình chọn file của hệ thống, không cần quyền đọc bộ nhớ.
- Định dạng: `.musicxml`, `.xml`, `.mxl`, `.mid`, `.midi`. File mất hoặc sai đuôi vẫn được nhận dạng theo nội dung.
- Giới hạn 20 MB. File được kiểm tra đọc được rồi mới lưu, sau đó copy vào bộ nhớ riêng của app.
- Báo lỗi tiếng Việt khi file hỏng, không có nốt, hoặc là trang web HTML tải nhầm.
- Mỗi bài hiện tên, tác giả, thời gian mở gần nhất và nhãn định dạng. Bài mở hoặc thêm gần nhất nằm trên cùng.
- Xoá bài (có hộp xác nhận).

## 2. Kết nối đàn

- Quét đàn Bluetooth MIDI trong 15 giây, nhận ra thiết bị qua dịch vụ MIDI hoặc tên giống đàn.
- Tuỳ chọn "Hiện mọi thiết bị Bluetooth" khi không thấy đàn.
- Đàn USB MIDI: tự kết nối khi mở app hoặc khi cắm vào lúc chưa có kết nối.
- Nhớ đàn Bluetooth dùng gần nhất và tự kết nối khi mở app.
- Mất kết nối Bluetooth thì thử lại sau 1, 2, 5 rồi 10 giây, tối đa 30 lần.
- Ngắt kết nối hoặc quên đàn.
- Trạng thái kết nối hiện ở thanh trên, bấm vào để mở màn hình kết nối.
- Hướng dẫn xử lý khi không tìm thấy đàn.

## 3. Màn hình chơi

### 3.1 Chế độ Wait
- App chờ bấm đủ mọi nốt của bước hiện tại rồi mới đi tiếp.
- Bấm sai: tô đỏ khi đang giữ phím, tính một lỗi, không chặn đi tiếp.

### 3.2 Chế độ Play
- Bài chạy theo tempo, có nút bắt đầu và tạm dừng, chờ 2 phách trước nốt đầu.
- Chấm nhịp: **Hoàn hảo** (±80 ms), **Tốt** (±200 ms), ngoài khoảng đó là sai, không bấm là trượt.
- Đổi tempo khi đang chạy vẫn giữ nguyên vị trí trong bài.

### 3.3 Hợp âm đánh cùng lúc
- 4 mức: tắt, 100 ms, 200 ms (mặc định), 400 ms. Áp dụng cho cả hai chế độ.
- Ở Wait mode, nếu đánh rải (còn giữ nốt trước, nốt sau đến muộn) thì phải đánh lại cả hợp âm.
- Ở Play mode, nốt đến muộn bị tính sai.

### 3.4 Luyện tập
- **Chọn tay:** trái, phải hoặc cả hai. Tay không luyện bị làm mờ. Đổi tay thì bài chạy lại.
- **Tempo:** 25% đến 150% tempo gốc. Chỉnh bằng thanh trượt, ±1, ±5, gõ số, nút 50/75/100%, nút về gốc. File không có tempo thì dùng 120 BPM. Bài đổi tempo giữa chừng vẫn giữ đúng tỉ lệ.
- **Chuyển ô nhịp:** nút ◀ ▶ để tập từ một ô bất kỳ, bỏ qua ô không có nốt của tay đang luyện.
- **Loop đoạn:** chọn ô đầu và ô cuối. Ở Play mode nghỉ 2 giây giữa hai lượt.
- **Chơi lại:** từ đầu ô hiện tại, đầu bài hoặc đầu đoạn loop.

### 3.5 Hiển thị
- **Khuông nhạc:** khuông đôi, con trỏ cam tự cuộn theo, nốt đã xong tô xanh (đúng) hoặc đỏ (sai, trượt).
- **Nốt rơi:** thanh nốt rơi xuống đúng phím, ghi tên nốt và số ô, hai tay khác màu.
- Bật, tắt số ô nhịp và số ngón tay (số ngón chỉ hiện nếu file có ghi).
- Dòng gợi ý: tay đang luyện, bước hiện tại / tổng số bước, nốt cần bấm.
- Màu cam chủ đạo, sáng hoặc tối theo hệ thống. Màn hình không tự tắt khi đang tập.

### 3.6 Bàn phím ảo
- Tối thiểu C2 đến B5, mở rộng theo bài, tự cuộn tới phím cần bấm.
- Tô phím cần bấm, phím đúng, phím sai.
- Chạm nhiều ngón cùng lúc, dùng để tập khi không có đàn.

### 3.7 Tổng kết
- Hiện khi hết bài (không hiện khi đang loop): điểm %, số nốt đúng, số lần bấm sai, số hợp âm không cùng lúc.
- Play mode hiện thêm Hoàn hảo, Tốt, Trượt.
- Công thức điểm: (nốt đúng − 0,25 × lần sai) / tổng số nốt.

## 4. Ghi phần đánh và xuất cho AI nhận xét

### 4.1 Cách dùng
- Bấm **●** ở màn chơi: bài quay về đầu ô đang tập (đang Loop là đầu đoạn) và bắt đầu ghi. Dải "Đang ghi" hiện thời gian và số nốt đã bấm.
- Bấm **■** hoặc đánh hết bài thì dừng. Đổi tay, chế độ, ô nhịp, loop, mức hợp âm, chơi lại hoặc rời màn chơi cũng dừng và lưu.
- Bản ghi không có nốt nào thì không lưu.
- Hộp tóm tắt có **Chia sẻ** (Drive, Gmail, app AI...), **Xoá**, **Đóng**.
- Menu ⋯ có 5 bản ghi gần nhất của bài.

### 4.2 Số liệu

| Số liệu | Chế độ |
|---------|--------|
| Đúng, sai, trượt, muộn hợp âm theo ô nhịp | Cả hai |
| Đúng, trượt, muộn hợp âm theo tay | Cả hai |
| Sớm hay muộn, độ đều so với đồng hồ | Play |
| Giữ nốt đủ hay ngắt sớm | Play |
| Tempo thực tế, độ đều, nhanh hay chậm dần, chỗ khựng | Wait |
| Khoảng cách giữa các nốt của hợp âm | Cả hai |
| Lực bấm, pedal | Đàn thật |
| Thời gian đánh mỗi ô và trung bình | Wait |
| Ô nên tập (nhiều lỗi, chậm, hở luyến) | Cả hai |
| So với lượt trước cùng chế độ và cùng tay | Cả hai |
| Dấu luyến: ngón có nối liền không, chỗ hở có được pedal che không | Đàn thật, file MusicXML |

- Hộp tóm tắt hiện ô nên tập, so với lượt trước, đúng sai, nhịp, dấu luyến, lực bấm và độ lệch giữa hai tay, nốt quá nhẹ, giữ nốt và bảng theo ô. Pedal và số đếm theo tay chỉ nằm trong file.
- Hộp tóm tắt chia ba cột trên tablet ngang; bảng theo ô cuộn được khi quá 17 ô.
- Menu ⋯ có **So sánh các bản ghi**: mỗi lượt một dòng, tô xanh giá trị tốt nhất trong các lượt cùng đoạn, cùng chế độ và tay.
- Menu ⋯ có mục xoá tất cả bản ghi của bài đang mở (có hỏi lại).
- Đo nhịp ở Wait mode cần ít nhất 8 khoảng không bấm sai. Mất gấp đôi thời gian so với tempo đang đánh mới tính là khựng.
- Dấu luyến: nhả nốt trước sớm hơn nốt sau quá 30 ms là hở. Giữ chồng nốt không bị tính lỗi; hai nốt kế nhau trùng cao độ không được chấm.
- Tempo được tách theo ô một tay và ô ghép hai tay. Một ô lẻ nằm giữa hai ô hai tay (tay kia đang giữ nốt) tính là hai tay.
- Nhanh hay chậm dần chỉ so trong cùng một nhóm, cần ít nhất 8 khoảng.
- Phím bấm sai không gán được cho tay nào.

### 4.3 File báo cáo
- JSON, tên `PianoCam_<bài>_<yyyyMMdd-HHmm>.json`, lưu trong bộ nhớ riêng của app.
- Gồm hướng dẫn cho AI, cấu hình lần tập, số liệu tổng hợp, bảng theo ô nhịp, từng nốt và pedal.
- Cả bài Little Life khoảng 43 KB.

## 5. Lưu cài đặt

| Phạm vi | Được lưu |
|---------|----------|
| Riêng từng bài | Tempo, tay đang luyện, đoạn loop |
| Chung cho mọi bài | Kiểu hiển thị, mức hợp âm, số ô nhịp, số ngón tay, đàn dùng gần nhất |

## 6. Giới hạn hiện tại

- Không phát âm thanh.
- Pedal và lực bấm phím chỉ được ghi lại, không tính vào điểm.
- Chưa có: phát lại bản ghi, xuất `.mid`, tự đẩy lên Drive, so sánh nhiều lần tập.
- MusicXML: chưa hỗ trợ dấu nhắc lại (repeat, volta, D.C.) và dạng `score-timewise`. Nốt hoa mỹ bị bỏ qua.
- File MIDI:
  - Chỉ nhận format 0 và 1.
  - Sheet được dựng lại: nốt làm tròn về móc kép, hoá biểu luôn là C, chỉ dùng số chỉ nhịp đầu tiên.
  - Có từ 2 track thì track đầu là tay phải, các track còn lại là tay trái. Chỉ 1 track thì chia tại Đô giữa.
- Chưa có: đọc PDF, bài có sẵn, mở file từ app khác, đồng bộ cloud.
- Kế hoạch có nút "Bài tiếp" ở màn tổng kết, hiện chỉ có "Chơi lại" và "Đóng".
