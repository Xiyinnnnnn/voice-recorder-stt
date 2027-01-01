# voice-recorder-stt

[Fossify Voice Recorder](https://github.com/FossifyOrg/Voice-Recorder) 的 fork：录音后可离线转文字，并按说话人分段。

## 内置转文字模型

全离线，清单里 `INTERNET` / `ACCESS_NETWORK_STATE` 已剥离。流程：解码音频 → 16 kHz 单声道 → 说话人分段 → 逐段识别 → 输出「说话人N：文本」。

| 用途 | 模型 | 来源 |
|---|---|---|
| 语音识别 | SenseVoice small int8（zh/en/ja/ko/yue，语言自动） | sherpa-onnx |
| 说话人分段 | pyannote segmentation 3.0 int8 | sherpa-onnx |
| 说话人嵌入 | 3D-Speaker CAM++ zh/en 16k common advanced | sherpa-onnx |
| 运行时 | sherpa-onnx 2.0.4，arm64-v8a | sherpa-onnx |

权重与 aar 不入库：`sh get_models.sh` 一次拉齐到 `app/libs/` 与 `app/src/main/assets/stt/`。
用法：录音列表长按选中一条 → 菜单「转文字」。

## 致谢

- **Fossify Voice Recorder** — 上游，本项目的全部录音与播放功能来自它
- **sherpa-onnx**（k2-fsa）— 离线推理运行时与 Android 绑定
- **SenseVoice**（FunAudioLLM / 阿里通义实验室）— 语音识别模型
- **pyannote.audio** — 说话人分段模型
- **3D-Speaker**（阿里达摩院）CAM++ — 说话人嵌入模型

许可证：GPL-3.0（继承自 Fossify Voice Recorder）
