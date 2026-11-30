package com.p2s.mixin;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.util.Language;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

/** Loads P2S en_us fallback strings into vanilla Language on startup/dedicated server (no fabric-resource-loader on MC 1.13.2). */
@Mixin(Language.class)
public abstract class LanguageMixin {
    @Shadow
    @Final
    private static Pattern TOKEN_PATTERN;

    @Shadow
    @Final
    private Map<String, String> translations;

    @Inject(method = "<init>()V", at = @At("RETURN"))
    private void p2s$loadDefaultLang(CallbackInfo info) {
        try (InputStream stream = LanguageMixin.class.getResourceAsStream("/assets/prompt2structure/lang/en_us.json")) {
            if (stream == null) {
                return;
            }
            JsonObject root = new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), JsonObject.class);
            if (root == null) {
                return;
            }
            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                JsonElement val = entry.getValue();
                if (val != null && val.isJsonPrimitive()) {
                    String formatted = TOKEN_PATTERN.matcher(val.getAsString()).replaceAll("%$1s");
                    this.translations.put(entry.getKey(), formatted);
                }
            }
        } catch (Exception ignored) {
        }
    }
}
