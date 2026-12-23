# Kế hoạch: ghi lại phần đánh và xuất cho AI nhận xét

## Mục tiêu

Bấm nút ghi, đánh đàn, bấm dừng, rồi chia sẻ một file báo cáo (lên Drive hoặc gửi thẳng cho AI). App tự tính số liệu, AI chỉ diễn giải.

**Chưa làm ở bản này:** đăng nhập Google, tự đẩy lên Drive, gọi AI trong app, ghi âm thanh, phát lại trong app.

## Quyết định chính

- **Engine là nguồn chấm duy nhất.** `WaitModeEngine` và `PlayModeEngine` ghi nhật ký chấm từng nốt. Không viết bộ khớp nốt thứ hai, để số trong báo cáo khớp với điểm trên màn hình.
- **Tính số liệu trong `core/`** bằng Kotlin thuần, test được trên JVM.
- **Lưu thành file** trong `filesDir/recordings/`, không đổi database.
- **Một bản ghi ứng với một cấu hình.** Đổi tay, chế độ, loop, ô nhịp, mức hợp âm hoặc bấm chơi lại thì bản ghi dừng và được lưu.

## Cách dùng

1. Ở màn chơi, bấm nút **●**. Bài quay về chỗ bắt đầu hiện tại và nút chuyển sang trạng thái đang ghi.
2. Play mode: bấm ▶ để chạy. Wait mode: đánh luôn.
3. Bấm **■**, hoặc hết bài thì tự dừng.
4. Hộp thoại hiện tóm tắt và hai nút **Chia sẻ**, **Xoá**.

Rời màn chơi khi đang ghi thì bản ghi vẫn được lưu. Bản ghi không có nốt nào thì bỏ.

## Các bước làm

### Bước 1: Ghi đủ dữ liệu thô (`core/`)
- `MidiEventParser`: đọc thêm pedal (CC64). Đưa pedal ra bằng luồng riêng để engine không phải đổi.
- `Recording`: danh sách sự kiện gồm cao độ, lực bấm, nhấn hay nhả, thời điểm, nguồn (đàn thật hay bàn phím ảo).
- Phím còn giữ lúc dừng thì đóng tại thời điểm dừng.

**Kiểm tra:** unit test cho pedal, cặp nhấn nhả, phím còn giữ.

### Bước 2: Nhật ký chấm (`core/engine`)
Mỗi mục gồm: lượt loop, bước, ô nhịp, tay, nốt cần bấm, nốt đã bấm, kết quả (`đúng`, `sai`, `trượt`, `muộn hợp âm`).

- Play mode: thêm `offsetMs` có dấu (âm là sớm, dương là muộn).
- Wait mode: thêm thời điểm bấm của bước (nốt đầu tiên trong lần đánh đúng) và thời gian từ lúc bước hiện ra đến lúc bấm đủ.

**Kiểm tra:** số nốt đúng, sai, trượt trong nhật ký bằng đúng `PracticeStats`, kể cả khi loop và đổi tempo giữa chừng.

### Bước 3: Tính số liệu (`core/analysis`)

| Số liệu | Cách tính | Chế độ |
|---------|-----------|--------|
| Lỗi theo ô nhịp và từng tay | Đếm từ nhật ký | Cả hai |
| Xu hướng sớm, muộn | Trung vị `offsetMs` | Play |
| Độ đều nhịp | Độ lệch chuẩn `offsetMs` | Play |
| Tempo thực tế | Trung vị thời gian mỗi phách, đổi ra BPM | Wait |
| Độ đều nhịp | Trung vị độ lệch (%) so với tempo thực tế | Wait |
| Xu hướng tempo | So nửa đầu với nửa sau (nhanh dần, chậm dần) | Wait |
| Chỗ khựng | Khoảng mất gấp đôi thời gian so với tempo thực tế, kèm ô nhịp | Wait |
| Giữ nốt | Thời gian giữ thật chia cho thời gian theo bản nhạc | Play |
| Lực bấm | Trung bình và độ lệch theo từng tay | Đàn thật |
| Hợp âm | Khoảng cách giữa nốt đầu và nốt cuối | Cả hai |
| Pedal | Số lần đạp và thời điểm theo ô nhịp | Đàn thật |

#### Đo nhịp ở Wait mode

Với hai bước liên tiếp: `thời gian mỗi phách = (t2 − t1) / số phách giữa hai bước` theo bản nhạc.

- Chia thêm cho tempo map để bài đổi tempo giữa chừng không bị tính là đánh không đều.
- Khoảng có bấm sai bị loại khỏi tempo, độ đều và xu hướng, nhưng vẫn được xét là chỗ khựng.
- Không tính khoảng nối giữa hai lượt loop.
- Các khoảng ngắn hơn 1 phách được gộp cho đủ 1 phách, để giảm nhiễu do độ trễ Bluetooth.
- Dưới 8 khoảng sạch thì ghi "chưa đủ dữ liệu".
- Tempo đã chọn chỉ để đối chiếu, đánh chậm mà đều vẫn tính là đều.
- Ô một tay và ô hai tay được đo riêng (nhóm cần ít nhất 6 khoảng); xu hướng và độ đều chỉ so trong cùng nhóm.

Ngưỡng khựng ban đầu là 25%, sau bản ghi đầu tiên với đàn thật đã nâng lên gấp đôi vì báo quá nhiều chỗ.

Số liệu không tính được thì ghi `null`, ví dụ lực bấm khi dùng bàn phím ảo.

**Kiểm tra:** unit test với bản ghi dựng sẵn có độ lệch biết trước, gồm bài đánh đều nhưng chậm, đánh chậm dần, và có nốt sai giữa chừng.

### Bước 4: Xuất báo cáo
Một file JSON, tên dạng `PianoCam_<bai>_<yyyyMMdd-HHmm>.json`:

```json
{
  "version": 1,
  "guide": "Ý nghĩa các trường, đơn vị, và yêu cầu nhận xét",
  "session": { "song": "", "mode": "PLAY", "hands": "BOTH", "bpm": 90, "tempoPercent": 75, "loop": null, "input": "midi" },
  "summary": {},
  "byMeasure": [],
  "notes": [],
  "pedal": []
}
```

Trường `guide` giúp dán file vào bất kỳ AI nào cũng nhận xét được mà không phải giải thích lại.

**Kiểm tra:** xuất bài Little Life cả bài, đảm bảo file đủ nhỏ để gửi cho AI (mục tiêu dưới 200 KB).

### Bước 5: Giao diện (`app/`)
- Nút ● / ■ trên thanh điều khiển của `PlayerScreen`.
- Hộp thoại sau khi ghi (có phần nhịp như trong [theme-preview.html](theme-preview.html)), và mục "Bản ghi gần đây" trong menu ⋯ để chia sẻ lại hoặc xoá.
- Chia sẻ bằng `ACTION_SEND` qua `FileProvider` (thêm vào `AndroidManifest.xml`).

**Kiểm tra trên máy thật với đàn:** ghi ở cả hai chế độ, chia sẻ lên Drive, mở file và đối chiếu vài ô nhịp cố ý đánh sai, sớm, muộn.

## Rủi ro

- **Độ trễ Bluetooth** có thể làm mọi nốt trông như bị muộn. Báo cáo ghi rõ loại kết nối, và `guide` dặn AI không kết luận "bấm muộn" chỉ từ một độ lệch đều nhỏ.
- **Play mode tính sai với độ lệch trên 200 ms**, nên nốt đó không có `offsetMs`. Nhật ký ghi thêm bước gần nhất cùng cao độ để vẫn biết là bấm lệch hay bấm nhầm.

## Để sau

Xuất `.mid`, so sánh nhiều lần tập, tự đẩy lên Drive, AI nhận xét ngay trong app.
