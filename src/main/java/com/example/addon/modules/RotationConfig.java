package com.example.addon.modules;

import com.example.addon.Manager.RotationSettings;
import com.example.addon.TianyiAddon;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;

public class RotationConfig extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Boolean> interactRotation = sgGeneral.add(new BoolSetting.Builder()
        .name("交互旋转")
        .description("在交互时暂用真实视角")
        .defaultValue(RotationSettings.interactRotation)
        .onChanged(v -> RotationSettings.interactRotation = v)
        .build()
    );

    public final Setting<Boolean> grimRotation = sgGeneral.add(new BoolSetting.Builder()
        .name("Grim 旋转包")
        .description("Snap 时发送 Full 包")
        .defaultValue(RotationSettings.grimRotation)
        .onChanged(v -> RotationSettings.grimRotation = v)
        .build()
    );

    public final Setting<Boolean> snapBackForce = sgGeneral.add(new BoolSetting.Builder()
        .name("SnapBack 强制")
        .description("瞬间发送 Full 包恢复旋转")
        .defaultValue(RotationSettings.snapBackForce)
        .onChanged(v -> RotationSettings.snapBackForce = v)
        .build()
    );

    public final Setting<Boolean> snapBackTick = sgGeneral.add(new BoolSetting.Builder()
        .name("SnapBack Tick")
        .description("在下个移动包中自动恢复旋转 (快)")
        .defaultValue(RotationSettings.snapBackTick)
        .onChanged(v -> RotationSettings.snapBackTick = v)
        .build()
    );

    public final Setting<Boolean> look = sgGeneral.add(new BoolSetting.Builder()
        .name("自动瞄准")
        .description("未指定目标时自动看向 directionVec")
        .defaultValue(RotationSettings.look)
        .onChanged(v -> RotationSettings.look = v)
        .build()
    );

    public final Setting<Double> rotateTime = sgGeneral.add(new DoubleSetting.Builder()
        .name("瞄准持续时间")
        .description("lookAt 目标的有效时间 (秒)")
        .defaultValue(RotationSettings.rotateTime)
        .min(0.5)
        .max(10)
        .onChanged(v -> RotationSettings.rotateTime = v)
        .build()
    );

    public final Setting<Double> steps = sgGeneral.add(new DoubleSetting.Builder()
        .name("平滑步长")
        .description("每 tick 最大旋转角度比例 (0~1)")
        .defaultValue(RotationSettings.steps)
        .range(0.1, 1.0)
        .onChanged(v -> RotationSettings.steps = v.floatValue())
        .build()
    );

    public final Setting<Boolean> random = sgGeneral.add(new BoolSetting.Builder()
        .name("随机抖动")
        .description("模拟人手微颤")
        .defaultValue(RotationSettings.random)
        .onChanged(v -> RotationSettings.random = v)
        .build()
    );

    public final Setting<Boolean> movementSync = sgGeneral.add(new BoolSetting.Builder()
        .name("移动同步")
        .description("让移动方向跟随瞄准方向")
        .defaultValue(RotationSettings.movementSync)
        .onChanged(v -> RotationSettings.movementSync = v)
        .build()
    );

    public final Setting<Boolean> serverSide = sgGeneral.add(new BoolSetting.Builder()
        .name("服务端平滑")
        .description("基于上次发包角度平滑")
        .defaultValue(RotationSettings.serverSide)
        .onChanged(v -> RotationSettings.serverSide = v)
        .build()
    );

    public final Setting<Boolean> forceSync = sgGeneral.add(new BoolSetting.Builder()
        .name("强制同步")
        .description("将 lastYaw/Pitch 同步到客户端")
        .defaultValue(RotationSettings.forceSync)
        .onChanged(v -> RotationSettings.forceSync = v)
        .build()
    );

    public final Setting<Boolean> clientSync = sgGeneral.add(new BoolSetting.Builder()
        .name("渲染同步")
        .description("第三人称渲染跟随旋转")
        .defaultValue(RotationSettings.clientSync)
        .onChanged(v -> RotationSettings.clientSync = v)
        .build()
    );

    public RotationConfig() {
        super(TianyiAddon.CATEGORY, "旋转设置", "旋转管理器参数");
    }
}
