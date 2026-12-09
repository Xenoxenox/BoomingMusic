# BoomingMusic Audio Highlight Visualization

Domain vocabulary for visualizing long-form audio energy structure and navigating to highlight segments during playback.

## Language

**声能轮廓 (Energy Profile)**:
整条音频按时间粒度聚合而成的能量分布序列，用于直观呈现全曲的声强起伏与结构轮廓。
_Avoid_: 波形数据、振幅数组、音频热力图

**高能区段 (Highlight Segment)**:
从声能轮廓及相关声学特征中自动识别出的、具备持续能量抬升并剔除瞬态尖峰的连续时间区间，是用户快速跳转的最小语义单位。
_Avoid_: 高能片段、高能点、精彩片段、峰值点

**长音频 (Long-Form Audio)**:
时长达到设定阈值、自动激活高能区段识别与多级精准定位能力的单条音频。
_Avoid_: 录播、大文件、ASMR 文件

**瞬态尖峰 (Transient Spike)**:
持续时间短于高能区段门槛的高幅瞬时噪声（如咳嗽、敲麦、爆音），在声能分析中予以压制且不构成高能区段。
_Avoid_: 假高能、噪音、毛刺

**基线能量 (Baseline Energy)**:
单条音频用于衡量相对起伏的常规能量参考水平，决定该曲目是否存在显著高于常规的高能区段。
_Avoid_: 平均音量、底噪、阈值

**局部放大时间轴 (Zoom Strip)**:
以当前播放或拖动位置为中心按需展开的高分辨率局部波形视图，用于在长音频中执行秒级精准定位。
_Avoid_: 放大镜、二级进度条、细粒度轨道

**跳转提前量 (Lead-in)**:
跳转至高能区段时相对判定起点向前预留的缓冲时长，保证听感自然渐入。
_Avoid_: 偏移量、前移秒数
