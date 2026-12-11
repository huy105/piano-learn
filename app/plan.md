# Plan coding: Piano Learning App (kiểu Flowkey)

## Context
Mục tiêu là làm một app Android học piano theo [yeu-cau.md](yeu-cau.md): nhận MIDI từ đàn qua Bluetooth, hiển thị sheet nhạc dạng khuông nhạc, kiểm tra người chơi bấm đúng hay sai (Wait mode và Play mode), chỉnh tempo bằng BPM, chọn tay, loop đoạn, load file MusicXML/MIDI, UI màu cam.
Dự án làm từ đầu, chưa có code.

## Công nghệ

| Hạng mục | Lựa chọn |
|----------|----------|
| Ngôn ngữ | Kotlin, Coroutines + Flow |
| UI | Jetpack Compose + Material 3, theme cam |
| Kiến trúc | MVVM, một module `app`, chia package theo tính năng |
| MIDI | `android.media.midi` (`MidiManager.openBluetoothDevice`); USB MIDI dùng chung API, tiện để test |
| BLE | `BluetoothLeScanner`, lọc theo BLE-MIDI service UUID `03B80E5A-EDE8-4B33-A751-6CE34EC4C700` |
| Hiển thị sheet | OpenSheetMusicDisplay (OSMD) trong WebView, file JS đóng gói trong `assets` (chạy offline) |
| Parse MusicXML | `XmlPullParser` tự viết; giải nén `.mxl` bằng `ZipInputStream` |
| Parse MIDI file | Tự viết bộ đọc SMF (format 0/1) |
| Lưu trữ | Room (thư viện bài), DataStore (cài đặt, thiết bị MIDI gần nhất) |
| SDK | minSdk 26, targetSdk mới nhất |

## Cấu trúc package
```
com.example.pianoapp
├── ui/theme/          Theme cam (Color, Type, Theme)
├── ui/library/        Màn hình thư viện bài + nút "Thêm bài"
├── ui/player/         Màn hình chơi: SheetView (WebView), VirtualKeyboard, thanh điều khiển
├── ui/midi/           Màn hình quét và kết nối thiết bị BLE-MIDI
├── midi/              MidiConnectionManager, BleMidiScanner, MidiEventParser
├── score/model/       Score, Measure, NoteEvent, TempoMap, Hand
├── score/parser/      MusicXmlParser, MxlUnzipper, MidiFileParser, MidiToMusicXml
├── engine/            PracticeEngine, WaitModeEngine, PlayModeEngine, ScoreCalculator, TempoController
├── data/              Room (SongEntity, SongDao), SongRepository, FileImporter, SettingsStore
└── MainActivity, Navigation
```

## Mô hình dữ liệu chính
- `NoteEvent(pitch: Int, startBeat: Double, durationBeats: Double, hand: Hand, measureIndex: Int)`.
- `Score(title, notes, measures, tempoMap, timeSignature)`.
- `TempoMap`: danh sách `(beat, bpm)` từ file; mặc định 120 BPM nếu file không có.
- `Step`: nhóm các nốt có cùng `startBeat` (một hợp âm), gồm nốt của cả hai tay. Đây là đơn vị để chấm và để đồng bộ với con trỏ OSMD.

## Thiết kế UI tham chiếu
File mẫu: [theme-preview.html](theme-preview.html) (mở bằng trình duyệt). Code UI phải bám theo file này.
- **Bảng màu:** Material 3, seed `#FF7A00`, có cả light và dark. Phần 8 của file mẫu sinh sẵn `Color.kt`.
- **Màu trạng thái nốt** (dùng chung cho sheet và bàn phím): cần bấm `noteTarget`, đúng `noteCorrect` (xanh), sai `noteWrong` (đỏ), con trỏ sheet màu cam trong suốt.
- **Màn hình chơi (tablet ngang):** thanh trên (nút back, tên bài, trạng thái MIDI) → thanh điều khiển (Wait/Play, Trái/Cả hai/Phải, chip tempo "90 BPM (75%)", Loop, restart, play/pause) → sheet khuông đôi → bàn phím ảo → dòng gợi ý nốt cần bấm.
- **Khuông đôi cho 2 tay:**
  - Khoá Sol = tay phải (staff 1), khoá Fa = tay trái (staff 2), nối bằng ngoặc, có nhãn "Tay phải" / "Tay trái".
  - Con trỏ phủ cả hai khuông.
  - Khi luyện một tay: nốt của tay còn lại vẫn hiện nhưng **làm mờ** (khoảng 30% opacity), con trỏ bỏ qua các step không có nốt của tay đang luyện.
  - Đổi tay thì bài bắt đầu lại từ step đầu.
- **Hợp âm:** phải bấm đủ tất cả nốt của step (cả hai tay nếu luyện cả hai) mới đi tiếp. Nốt đã bấm đúng giữ màu xanh trên phím và trên sheet trong lúc chờ các nốt còn lại; nốt sai nháy đỏ khoảng 300 ms và tô đỏ các nốt còn thiếu trên sheet.
- **Bàn phím ảo:** đủ rộng cho cả hai tay (tối thiểu C2 đến B5, nhãn ở mỗi nốt Đô), phím cần bấm của cả hai tay được highlight cùng lúc.
- **Dòng gợi ý:** dưới bàn phím hiện tay đang luyện, bước hiện tại / tổng số bước, và nốt cần bấm kèm tay, ví dụ "E4 (P) + C3 (T) + G3 (T)".
- **Thư viện bài:** danh sách bài (icon, tên, tác giả, thời gian, badge định dạng MusicXML/MXL/MIDI), nút nổi "＋ Thêm bài".
- **Tổng kết (Play mode):** vòng tròn % điểm, số nốt đúng, Hoàn hảo (±80 ms), Tốt (±200 ms), Sai/trượt, nút Chơi lại / Bài tiếp.

## Các giai đoạn

### Giai đoạn 1: Khung dự án và theme
- Tạo project Android (Compose, Gradle Kotlin DSL, version catalog).
- Theme cam Material 3 lấy màu từ [theme-preview.html](theme-preview.html) (light + dark, thêm màu `noteTarget`, `noteCorrect`, `noteWrong`), hỗ trợ màn hình ngang cho tablet.
- Navigation: Thư viện → Màn hình chơi; nút mở màn hình kết nối MIDI.

### Giai đoạn 2: Kết nối MIDI (yeu-cau 3.4)
- `BleMidiScanner`: xin quyền (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` từ API 31; `ACCESS_FINE_LOCATION` cho API thấp hơn), quét theo service UUID, trả danh sách thiết bị dạng Flow.
- `MidiConnectionManager`: `openBluetoothDevice` → mở output port → gắn `MidiReceiver`.
- `MidiEventParser`: đọc Note On / Note Off (Note On có velocity 0 tính là Note Off), phát `Flow<NoteInput(pitch, velocity, isOn, timestampNanos)>`.
- Lưu địa chỉ thiết bị gần nhất vào DataStore; khi mất kết nối thì tự kết nối lại với backoff (1s, 2s, 5s...).
- Trạng thái kết nối (`Disconnected / Scanning / Connecting / Connected`) hiện trên thanh trên cùng.
- Hỗ trợ cả thiết bị USB MIDI qua `MidiManager` (gần như không tốn thêm công).
- **Đầu vào giả để phát triển:** bấm trên bàn phím ảo cũng phát `NoteInput`, để test khi không có đàn.

### Giai đoạn 3: Nhập file và parse sheet nhạc (yeu-cau 3.5, 3.6)
- `FileImporter`: `ActivityResultContracts.OpenDocument()` với MIME `application/vnd.recordare.musicxml+xml`, `application/vnd.recordare.musicxml`, `text/xml`, `application/xml`, `audio/midi`, `audio/x-midi`, kèm kiểm tra phần mở rộng `.mxl/.musicxml/.xml/.mid/.midi`.
- Copy file vào `filesDir/songs/`, lưu metadata vào Room.
- `MusicXmlParser`: đọc `divisions`, `pitch` (step, alter, octave → số MIDI), `duration`, `chord`, `backup/forward`, `tie`, `staff` (staff 1 = tay phải, staff 2 = tay trái), `time`, `sound tempo` / `metronome`.
- `MxlUnzipper`: đọc `META-INF/container.xml` để tìm file chính.
- `MidiFileParser`: đọc tempo (`FF 51`), time signature (`FF 58`), note on/off theo tick → beat. Chia tay theo track (2 track) hoặc theo nốt Đô giữa (60) nếu chỉ có 1 track.
- `MidiToMusicXml`: lượng tử hoá về nốt móc kép, sinh MusicXML đơn giản (khuông đôi) để OSMD vẽ được file `.mid`.
- Báo lỗi rõ ràng (file hỏng, không có nốt, định dạng không hỗ trợ).

### Giai đoạn 4: Hiển thị sheet bằng OSMD
- `assets/osmd/index.html` + `opensheetmusicdisplay.min.js`.
- `SheetView` (Compose `AndroidView` + WebView) với cầu nối JS:
  - `loadScore(xml)`, `cursorReset()`, `cursorNext()`, `cursorGoToStep(i)`, `colorCurrentNotes(color)`, `scrollToCursor()`.
- Đồng bộ: Kotlin dựng danh sách `Step` từ cùng file MusicXML; mỗi lần OSMD `cursor.next()` ứng với một `Step` (cả hai đi theo các thời điểm bắt đầu nốt). Kiểm tra khi load: nếu số step lệch thì ghi log và dùng `cursorGoToStep` theo timestamp.

### Giai đoạn 5: Bàn phím ảo (yeu-cau 3.2)
- `VirtualKeyboard` vẽ bằng Compose Canvas, mặc định hiện dải phím bao quanh các nốt của bài, có thể cuộn đủ 88 phím.
- Trạng thái mỗi phím: bình thường / cần bấm (cam nhạt) / bấm đúng (xanh) / bấm sai (đỏ).
- Chạm vào phím phát `NoteInput` (đầu vào giả ở giai đoạn 2).

### Giai đoạn 6: Engine luyện tập (yeu-cau 3.1, 3.3)
- `PracticeEngine` (interface chung): nhận `Flow<NoteInput>`, phát `StateFlow<PracticeState>` (step hiện tại, phím cần bấm, phím đúng/sai, điểm).
- **Chọn tay:** lọc `NoteEvent` theo `Hand` khi dựng danh sách step; bỏ qua step không còn nốt nào của tay đang luyện (nhưng con trỏ OSMD vẫn nhảy qua).
- **WaitModeEngine:** giữ tập nốt cần bấm của step hiện tại; nốt đúng → xanh và đánh dấu xong; nốt sai → đỏ (không chặn tiến); đủ nốt của hợp âm (trong cửa sổ khoảng 300 ms hoặc đang giữ) → sang step tiếp.
- **PlayModeEngine:** đồng hồ chạy theo `TempoController`; mỗi step có thời điểm mong đợi; nốt đến trong ±80 ms là "Hoàn hảo", ±200 ms là "Tốt", ngoài ra là trễ/sớm; step trôi qua không bấm thì tính là trượt.
- `ScoreCalculator`: tỉ lệ đúng nốt, tỉ lệ đúng nhịp, tổng kết sau bài.
- **TempoController (yeu-cau 3.3):**
  - Lưu tỉ lệ `ratio` (bên trong), hiển thị `BPM = BPM đầu bài × ratio` dạng "90 BPM (75%)".
  - Thời lượng 1 phách tại beat b = `60000 / (bpm(b) × ratio)` ms, lấy `bpm(b)` từ `TempoMap`.
  - Giới hạn ratio 25% đến 150%; thanh trượt, nút +/− (1 và 5 BPM), ô nhập số, nút nhanh 50/75/100%, nút reset.
- **Loop:** chọn ô nhịp bắt đầu và kết thúc; hết đoạn thì quay lại step đầu của ô nhịp bắt đầu (cả engine và con trỏ OSMD).

### Giai đoạn 7: Màn hình chơi và hoàn thiện
- Bố cục: sheet ở trên, bàn phím ảo ở dưới, thanh điều khiển (Wait/Play, tay, tempo, loop, play/pause, restart).
- Thư viện bài: danh sách, xoá bài, lưu cài đặt riêng từng bài (tempo, tay, loop) vào Room.
- Màn hình tổng kết điểm sau khi chơi xong ở Play mode.

## Ngoài phạm vi (để sau)
PDF/OMR, âm thanh phát nốt, mở file từ app khác, bài có sẵn, cloud sync, gợi ý ngón tay.

## Kiểm thử và xác nhận
- **Unit test (JVM):**
  - `MusicXmlParser`: file mẫu có hợp âm, `backup`, `tie`, 2 staff, đổi tempo; so số nốt, pitch, beat.
  - `MidiFileParser`: file .mid 1 track và 2 track, có đổi tempo.
  - `TempoController`: 120 BPM gốc chọn 90 → ratio 0.75; thời lượng phách đúng công thức; tempo map nhiều đoạn.
  - `WaitModeEngine` / `PlayModeEngine`: đưa chuỗi `NoteInput` giả, kiểm tra tiến step, màu đúng/sai, điểm, loop, lọc tay.
- **Trên máy thật / emulator:**
  - Không có đàn: dùng bàn phím ảo làm đầu vào, chơi hết một bài MusicXML ở Wait mode.
  - Có đàn BLE-MIDI: quét, kết nối, tắt Bluetooth của đàn rồi bật lại để kiểm tra tự kết nối lại.
  - Load file `.mxl`, `.musicxml`, `.mid` và một file hỏng (phải báo lỗi, không crash).
  - Kiểm tra con trỏ OSMD đi khớp với step của engine khi chọn tay, đổi tempo, loop.
  - Bài 2 tay có hợp âm: luyện cả hai tay phải bấm đủ nốt hai tay mới đi tiếp; luyện một tay thì tay kia bị làm mờ và không chặn tiến.
  - So giao diện với [theme-preview.html](theme-preview.html) ở cả light và dark.
