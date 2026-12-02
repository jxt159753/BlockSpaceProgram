package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class HandoffPlotVisibilityPlugin implements IMixinConfigPlugin {
    private static final Set<String> RENDER_METHODS = Set.of("renderSectionLayer", "renderAfterSections", "renderBlockEntities");
    private boolean warned;

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (warned || !mixinClassName.endsWith(".HandoffPlotVisibilityMixin")) {
            return;
        }
        var hookedMethods = targetClass.methods.stream()
                .filter(method -> RENDER_METHODS.contains(method.name))
                .filter(method -> {
                    for (var instruction : method.instructions) {
                        if (instruction instanceof MethodInsnNode call && call.owner.equals(targetClass.name)
                                && call.name.endsWith("bsp$hideReplacingPlot")) {
                            return true;
                        }
                    }
                    return false;
                })
                .map(method -> method.name).distinct().count();
        if (hookedMethods < RENDER_METHODS.size()) {
            warned = true;
            LogUtils.getLogger().warn("Could not install all handoff visibility hooks in {}. The destination hull may be drawn during handoff.",
                    targetClassName);
        }
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
