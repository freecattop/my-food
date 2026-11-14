package com.freecat.myrecipe.transfer;

import android.graphics.Bitmap;
import android.util.Base64;

import com.google.gson.Gson;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public class RecipeQrCodec {
    private static final String PREFIX = "MYRECIPEQR1:";
    private static final int MAX_QR_BYTES = 1800;
    private static final String CAPACITY_ERROR = "当前菜谱文字内容较多，超出单张二维码容量，请使用 .myrecipe 文件分享";
    private final Gson gson = new Gson();

    public String encode(RecipePackageExporter.ExportRecipe recipe) throws IOException {
        if (recipe == null) {
            throw new IllegalArgumentException("菜谱不存在");
        }
        QrRecipe payload = QrRecipe.from(recipe);
        byte[] compressed = gzip(gson.toJson(payload).getBytes(StandardCharsets.UTF_8));
        String value = PREFIX + Base64.encodeToString(compressed, Base64.URL_SAFE | Base64.NO_WRAP);
        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_QR_BYTES) {
            throw new IllegalArgumentException(CAPACITY_ERROR);
        }
        return value;
    }

    public RecipePackageExporter.ExportRecipe decode(String value) throws IOException {
        if (value == null || !value.startsWith(PREFIX)) {
            throw new IOException("不是蓝味食笺菜谱二维码");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_QR_BYTES) {
            throw new IOException("二维码内容超出安全容量");
        }
        try {
            byte[] compressed = Base64.decode(value.substring(PREFIX.length()), Base64.URL_SAFE | Base64.NO_WRAP);
            QrRecipe payload = gson.fromJson(new String(ungzip(compressed), StandardCharsets.UTF_8), QrRecipe.class);
            if (payload == null || payload.v != 1) {
                throw new IOException("二维码菜谱格式不受支持");
            }
            return payload.toExportRecipe();
        } catch (RuntimeException exception) {
            throw new IOException("二维码内容无效", exception);
        }
    }

    public String generatePngDataUrl(String value) throws WriterException {
        EnumMap<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 2);
        BitMatrix matrix = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 720, 720, hints);
        Bitmap bitmap = Bitmap.createBitmap(matrix.getWidth(), matrix.getHeight(), Bitmap.Config.ARGB_8888);
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                bitmap.setPixel(x, y, matrix.get(x, y) ? 0xff1f2933 : 0xffffffff);
            }
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        bitmap.recycle();
        return "data:image/png;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
    }

    private byte[] gzip(byte[] input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
            gzip.write(input);
        }
        return output.toByteArray();
    }

    private byte[] ungzip(byte[] input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(input))) {
            byte[] buffer = new byte[2048];
            int count;
            while ((count = gzip.read(buffer)) != -1) {
                output.write(buffer, 0, count);
                if (output.size() > 1024 * 1024) {
                    throw new IOException("二维码菜谱内容过大");
                }
            }
        }
        return output.toByteArray();
    }

    private static class QrRecipe {
        int v = 1;
        String t;
        String c;
        Integer u;
        int d;
        String n;
        List<QrIngredient> i = new ArrayList<>();
        List<QrStep> s = new ArrayList<>();

        static QrRecipe from(RecipePackageExporter.ExportRecipe source) {
            QrRecipe target = new QrRecipe();
            target.t = source.title;
            target.c = source.categoryName;
            target.u = source.cookTime;
            target.d = source.difficulty;
            target.n = source.notes;
            if (source.ingredients != null) {
                for (RecipePackageExporter.ExportIngredient item : source.ingredients) {
                    QrIngredient ingredient = new QrIngredient();
                    ingredient.n = item.name;
                    ingredient.a = item.amount;
                    target.i.add(ingredient);
                }
            }
            if (source.steps != null) {
                for (RecipePackageExporter.ExportStep item : source.steps) {
                    QrStep step = new QrStep();
                    step.d = item.description;
                    step.t = item.timerSeconds;
                    target.s.add(step);
                }
            }
            return target;
        }

        RecipePackageExporter.ExportRecipe toExportRecipe() {
            RecipePackageExporter.ExportRecipe recipe = new RecipePackageExporter.ExportRecipe();
            recipe.title = t;
            recipe.categoryName = c;
            recipe.cookTime = u;
            recipe.difficulty = d;
            recipe.notes = n;
            recipe.updatedAt = System.currentTimeMillis();
            recipe.coverImage = null;
            if (i != null) {
                for (int index = 0; index < i.size(); index++) {
                    QrIngredient source = i.get(index);
                    RecipePackageExporter.ExportIngredient item = new RecipePackageExporter.ExportIngredient();
                    item.name = source == null ? null : source.n;
                    item.amount = source == null ? null : source.a;
                    item.sortOrder = index;
                    recipe.ingredients.add(item);
                }
            }
            if (s != null) {
                for (int index = 0; index < s.size(); index++) {
                    QrStep source = s.get(index);
                    RecipePackageExporter.ExportStep item = new RecipePackageExporter.ExportStep();
                    item.stepNumber = index + 1;
                    item.description = source == null ? null : source.d;
                    item.timerSeconds = source == null ? 0 : source.t;
                    item.stepImage = null;
                    recipe.steps.add(item);
                }
            }
            return recipe;
        }
    }

    private static class QrIngredient {
        String n;
        String a;
    }

    private static class QrStep {
        String d;
        int t;
    }
}
