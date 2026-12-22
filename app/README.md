# Piano Cam: app học piano kiểu Flowkey

Tính năng: [tinh-nang.md](tinh-nang.md) · Yêu cầu: [yeu-cau.md](yeu-cau.md) · Plan: [plan.md](plan.md), [plan-ghi-am.md](plan-ghi-am.md) · Theme mẫu: [theme-preview.html](theme-preview.html)

## Cấu trúc

| Module | Nội dung | Cần Android SDK |
|--------|----------|-----------------|
| `core/` | Kotlin thuần: mô hình bài (`score/model`), đọc MusicXML / MXL / MIDI (`score/parser`), engine Wait/Play, tempo, loop (`engine`), tách byte MIDI (`midi`) | Không |
| `app/` | Android (Compose): theme cam, thư viện bài, màn hình chơi (sheet OSMD + bàn phím ảo), kết nối BLE/USB MIDI, Room, DataStore | Có |

Logic được tách ra `core/` để unit test chạy được bằng JVM thường, không cần emulator.

## Phiên bản Android

| Mục | Giá trị | Ý nghĩa |
|-----|---------|---------|
| `minSdk` | 26 | Android 8.0 trở lên mới cài được |
| `targetSdk` | 34 | Tối ưu cho Android 14 |
| `compileSdk` | 34 | Build bằng SDK của Android 14 |

- Android 12 trở lên là tốt nhất cho Bluetooth (quyền `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT`).
- Android 8 đến 11 vẫn quét và kết nối đàn được, nhưng phải bật Định vị để quét Bluetooth LE.
- Chưa kiểm tra trên thiết bị thật: các mức trên là theo cấu hình, chưa thử từng đời máy.

## Build và chạy

1. Mở thư mục này bằng Android Studio (bản mới, có JDK 17). Studio sẽ tạo `local.properties` chứa `sdk.dir`.
   Nếu module `app` không hiện ra, tạo `local.properties` với dòng `sdk.dir=<đường dẫn Android SDK>` rồi Sync lại.
2. Chạy cấu hình `app` trên máy thật hoặc emulator (Android 8.0 trở lên).
3. Không có đàn: dùng bàn phím ảo trên màn hình để chơi.

Build APK debug: `./gradlew :app:assembleDebug`, file ra tại `app/build/outputs/apk/debug/PianoCam-v<versionName>-debug.apk`.
Bản đã build sẵn có ở trang [Releases](https://github.com/huy105/piano-learn/releases).

Chạy unit test (không cần Android SDK):

```bash
./gradlew :core:test
```

## Ghi chú

- Sheet nhạc vẽ bằng [OpenSheetMusicDisplay](https://github.com/opensheetmusicdisplay/opensheetmusicdisplay) 1.8.9 (BSD-3-Clause), đóng gói trong `app/src/main/assets/osmd/` nên chạy offline.
- File `.mid` được chuyển sang MusicXML (lượng tử hoá nốt móc kép) để vẽ được; bản vẽ thô hơn MusicXML gốc.
- Chưa hỗ trợ dấu nhắc lại (repeat / volta) và nốt hoa mỹ (grace) trong MusicXML.
