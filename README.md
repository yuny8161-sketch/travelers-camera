# 旅行者相机 | Traveler's Camera

**TIS_缇鱼 · 0.1.0 · Minecraft Java 1.21.1 · Fabric**

在第一间木屋前拍两次。用「留影」保存旧屋，用「溯光」记下地点。等村子变成城市，把照片并排挂到墙上。一扇门通往过去，一扇门回到今天。

[中文完整玩法手册](GUIDE.zh-CN.md)

## Take your first photo

Equip the Traveler's Album in your off hand and the brass camera in your main hand. Sneak and right-click in the air to cycle modes. Press C to configure the camera. Right-click to frame the scene, then again to take a photo. Wait for capture to finish before opening the album.

- **Snapshot** saves a bounded, explorable copy of the scene. Hang it in a frame and invite friends inside.
- **Live travel** takes you back to the original location, including changes made since the photo was taken.
- **Creature photography** adds wildlife to your collection.

Use the pocket watch to return. Try a small capture first. Scenes are stored with the world. Back up the entire save before upgrading or resetting a scene.

## Installation and build

Use Minecraft Java 1.21.1, Java 21, Fabric Loader 0.20.1 or later and Fabric API for 1.21.1. Install the mod and Fabric API on the client and the dedicated server. The internal mod ID remains framebound.

Build with JDK 25 and a Java 21 compilation target. Run ./gradlew --no-daemon test build or gradlew.bat --no-daemon test build on Windows. The playable JAR is in build/libs.

## Credits

Original code is available under the [MIT License](LICENSE). The bundled album font retains its [SIL OFL 1.1 license](src/main/resources/assets/framebound/font/OFL.txt). See [audio credits](AUDIO_CREDITS.md) for the CC0 recordings.