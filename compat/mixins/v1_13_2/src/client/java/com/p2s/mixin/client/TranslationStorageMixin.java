package com.p2s.mixin.client;

import net.minecraft.client.resource.language.TranslationStorage;
import net.minecraft.resource.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/** Loads P2S client language files during vanilla language reload on MC 1.13.2 (no fabric-resource-loader). */
@Mixin(TranslationStorage.class)
public abstract class TranslationStorageMixin {
    @Shadow
    private void load(InputStream stream) {
    }

    @Inject(method = "load(Lnet/minecraft/resource/ResourceManager;Ljava/util/List;)V", at = @At("RETURN"))
    private void p2s$loadModLang(ResourceManager resourceManager, List<String> languages, CallbackInfo info) {
        if (languages == null) {
            return;
        }
        for (String lang : languages) {
            if (lang == null || lang.isEmpty()) {
                continue;
            }
            String path = "/assets/prompt2structure/lang/" + lang.toLowerCase(Locale.ROOT) + ".json";
            try (InputStream stream = TranslationStorageMixin.class.getResourceAsStream(path)) {
                if (stream != null) {
                    this.load(stream);
                }
            } catch (Exception ignored) {
            }
        }
    }
}
