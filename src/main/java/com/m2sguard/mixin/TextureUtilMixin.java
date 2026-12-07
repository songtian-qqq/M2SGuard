package com.m2sguard.mixin;

import java.io.InputStream;
import java.nio.ByteBuffer;

import com.m2sguard.FontSanitizer;
import com.m2sguard.GuardConfig;
import com.mojang.blaze3d.platform.TextureUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TextureUtil.class)
public abstract class TextureUtilMixin {

    @Inject(method = "readResource(Ljava/io/InputStream;)Ljava/nio/ByteBuffer;", at = @At("RETURN"))
    private static void m2sguard$stripFontBytecode(InputStream input, CallbackInfoReturnable<ByteBuffer> callback) {
        if (!GuardConfig.enabled) {
            return;
        }
        ByteBuffer buffer = callback.getReturnValue();
        if (buffer == null) {
            return;
        }
        FontSanitizer.Result result = FontSanitizer.sanitize(buffer);
        if (result.isModified() && GuardConfig.logStripped) {
            GuardConfig.LOGGER.info("[M2SGuard] 已剥离字体提示字节码: 字体数={}, 表={}, 字形={}",
                    result.getFaces(), result.getTables(), result.getGlyphs());
        }
    }
}