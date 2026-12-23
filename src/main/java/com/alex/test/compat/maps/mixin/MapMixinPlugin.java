package com.alex.test.compat.maps.mixin;

import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Applies each map mixin only when its map mod is installed, so the targets are never looked for without it
 * (the config is also optional, with nothing required).
 */
public final class MapMixinPlugin implements IMixinConfigPlugin {

    /** mixin class (simple name) -> the mod it hooks into */
    private static final Map<String, String> NEEDS = Map.of(
            "XaeroMinimapHighlightsMixin", "xaerominimap",
            "XaeroWorldMapHighlightsMixin", "xaeroworldmap",
            "DioramaRadarMixin", "diorama",
            "DioramaChildIconMixin", "diorama");

    private static boolean loaded(String modId) {
        try {
            LoadingModList mods = LoadingModList.get();
            return mods != null && mods.getModFileById(modId) != null;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String mod = NEEDS.get(mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1));
        return mod == null || loaded(mod);
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
