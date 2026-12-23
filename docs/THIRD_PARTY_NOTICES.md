# 第三方开源组件与模型声明（THIRD_PARTY_NOTICES）

漫藏（`com.mancang.shelf`）使用以下第三方开源组件与模型。各组件的版权归其各自作者所有，按下列许可分发；完整许可文本以各项目官方仓库为准。本文件随源码与 APK 一同分发，最后更新：v3.4.0（versionCode 10）。

## v3.4.0 新增：离线人物检测

| 名称 | 版本 / 文件 | 用途 | 许可 | 来源 |
|---|---|---|---|---|
| MediaPipe Tasks Vision（`com.google.mediapipe:tasks-vision`） | 0.10.14 | 在设备本机运行目标检测（`ObjectDetector`），用于章节缩略图的人物检测 | Apache License 2.0 | <https://github.com/google-ai-edge/mediapipe> · <https://maven.google.com/web/index.html#com.google.mediapipe:tasks-vision> |
| EfficientDet-Lite0（int8，目标检测模型） | `efficientdet_lite0_int8.tflite`，4,602,795 字节，内置路径 `app/src/main/assets/models/efficientdet_lite0_int8.tflite` | MediaPipe Object Detector 使用的离线模型，识别通用「人 / 人物」类别，不包含人脸识别特征 | Apache License 2.0（模型卡：EfficientDet-Lite0，COCO 数据集训练，由 Google 发布） | <https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/int8/latest/efficientdet_lite0_int8.tflite> · <https://ai.google.dev/edge/mediapipe/solutions/vision/object_detector/android> |

说明：

- 模型随 APK 打包，推理完全在本机 CPU 离线执行，不联网、不上传任何图片；应用仅保存裁剪后的章节缩略图缓存（`files/thumbs/chapter_auto/`），不保存人脸特征或识别结果。
- MediaPipe 的传递依赖（在 Release 包中由 R8 保留必要类与原始类名，见 `app/proguard-rules.pro`）包括：`com.google.flogger:flogger`（Apache-2.0）、`com.google.protobuf:protobuf-javalite`（BSD-3-Clause）、`com.google.guava:guava`（Apache-2.0）、AutoValue 注解（Apache-2.0，仅编译期）等；其许可分别归 Google / Square 等作者所有。
- Apache License 2.0 全文：<https://www.apache.org/licenses/LICENSE-2.0>；BSD-3-Clause 全文：<https://opensource.org/licenses/BSD-3-Clause>。

## 应用与测试使用的其他组件

| 组件 | 用途 | 许可 |
|---|---|---|
| AndroidX / Jetpack Compose / Material 3 / Lifecycle / Room | 界面、数据库 | Apache-2.0 |
| Coil（`io.coil-kt:coil-compose` 2.7.0） | 图片加载与缓存 | Apache-2.0 |
| Reorderable（`sh.calvin.reorderable` 2.3.3） | 书架 / 章节 / 图片拖动排序 | Apache-2.0 |
| kotlinx.coroutines / kotlinx.serialization | 协程、JSON | Apache-2.0 |
| Kotlin Standard Library | 语言运行时 | Apache-2.0 |
| JUnit 4 | 单元测试（仅测试编译路径，不进入 APK） | EPL-1.0 |

漫藏项目本身采用 MIT 许可，见仓库根目录 [`LICENSE`](../LICENSE)。