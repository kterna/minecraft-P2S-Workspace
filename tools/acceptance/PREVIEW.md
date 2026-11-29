### 世界预览与环绕相机

在 root 分配给此测试的、无待审文件的私有实例内执行：

```bash
python3 tools/acceptance/preview_suite.py --run-dir "$RUN" --game-dir "$RUN/game" \
  --output "$RUN/preview" --capture-script tools/acceptance/ui.py
```

如果测试供应商未启动，补 `--serve-fixture`，在本次场景期间托管同一临时回环模型端点。脚本依赖 X11/XTest、ffmpeg、目标模组的 `ClientPreviewStore` 和 `OrbitCamera`，及测试伴随模组的私有 `/preview` 读口、`/preview/frame`、`/preview/visibility`、`/preview/discard_receipt`。供给模块为 `preview_fixture.py`。一次只运行一个操作该游戏的场景。

`window-*.png` 是玩家窗口。其余世界帧是该次真实渲染的 GUI 合成前截图。记录逐个方块和中间空隙的真实投影位置，便于在相同相机下比较聚焦、非聚焦、隐藏和提交后的像素。删除夹具同时包含普通不透明石头和无可见模型的屏障，用于区分删除线的颜色与深度遮挡。另用真实鼠标检查右键拖动、按住右键滚轮、松开后的滚轮、中键复位和精确玩家坐标。应用/丢弃从客户端存储与服务端方块分别取证。

准备已应用的删除底材时暂时隐藏预览。单独使用 `--focused-addition-only` 可从默认可见状态正常暂存两个实心金块，不隐藏其首次聚焦渲染；建议安排在独立实例或整轮最后，便于保留失败游戏的日志。此前置路径与普通模式中的非焦点新增样本分别报告。
