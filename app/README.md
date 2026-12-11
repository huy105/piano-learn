# Piano Cam: app học piano kiểu Flowkey

Yêu cầu: [yeu-cau.md](yeu-cau.md) · Plan: [plan.md](plan.md) · Theme mẫu: [theme-preview.html](theme-preview.html)

## Cấu trúc

| Module | Nội dung | Cần Android SDK |
|--------|----------|-----------------|
| `core/` | Kotlin thuần: mô hình bài (`score/model`), đọc MusicXML / MXL / MIDI (`score/parser`), engine Wait/Play, tempo, loop (`engine`), tách byte MIDI (`midi`) | Không |
| `app/` | Android (Compose): theme cam, thư viện bài, màn hình chơi (sheet OSMD + bàn phím ảo), kết nối BLE/USB MIDI, Room, DataStore | Có |

Logic được tách ra `core/` để unit test chạy được bằng JVM thường, không cần emulator.

## Build và chạy

1. Mở thư mục này bằng Android Studio (bản mới, có JDK 17). Studio sẽ tạo `local.properties` chứa `sdk.dir`.
   Nếu module `app` không hiện ra, tạo `local.properties` với dòng `sdk.dir=<đường dẫn Android SDK>` rồi Sync lại.
2. Chạy cấu hình `app` trên máy thật hoặc emulator (Android 8.0 trở lên).
3. Không có đàn: dùng bàn phím ảo trên màn hình để chơi.

Chạy unit test (không cần Android SDK):

```bash
./gradlew :core:test
```

## Ghi chú

- Sheet nhạc vẽ bằng [OpenSheetMusicDisplay](https://github.com/opensheetmusicdisplay/opensheetmusicdisplay) 1.8.9 (BSD-3-Clause), đóng gói trong `app/src/main/assets/osmd/` nên chạy offline.
- File `.mid` được chuyển sang MusicXML (lượng tử hoá nốt móc kép) để vẽ được; bản vẽ thô hơn MusicXML gốc.
- Chưa hỗ trợ dấu nhắc lại (repeat / volta) và nốt hoa mỹ (grace) trong MusicXML.
