package com.p2s.mixin;

import com.google.gson.JsonElement;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.LevelGeneratorType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public class P2SServerMixin {
	@Inject(at = @At("HEAD"), method = "loadWorld")
	private void init(String levelId, String levelName, long seed, LevelGeneratorType levelType, JsonElement generatorOptions, CallbackInfo info) {
	}
}
