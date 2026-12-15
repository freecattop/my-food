package com.freecat.myrecipe.license;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaDrm;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.UUID;

/** 本地离线授权：设备码绑定，激活码由外部发码器使用 ECDSA P-256 签名。 */
public final class LicenseManager {
    /** 默认试用时长，单位为分钟；默认 30 天（1 个月 = 30 * 24 * 60 = 43200 分钟）。 */
    public static final long DEFAULT_TRIAL_MINUTES = 30L * 24L * 60L;
    private static final String PUBLIC_KEY_BASE64 = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEHhCzvtgcrQbXsj8CQkLnV6lQyxdPgj7qiHWEJ5kAMeAV8yo1Re2CpwImQHqPtobWGaX42lqAlosFBimtTkyrGA==";
    private static final String PREFS = "blue_flavor_license";
    private static final String FIRST_INSTALL_AT = "firstInstallAt";
    private static final String MAX_SEEN_TIMESTAMP = "maxSeenTimestamp";
    private static final String LICENSE_TYPE = "licenseType";
    private static final String LICENSE_EXPIRE_AT = "licenseExpireAt";
    private static final String ACTIVATION_CODE = "activationCode";
    private static final String BASE32_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final long DAY_MILLIS = 86400_000L;
    private static final long MINUTE_MILLIS = 60_000L;
    private static final long CLOCK_TOLERANCE_MILLIS = 60_000L;
    private static final UUID WIDEVINE_UUID = new UUID(0xEDEF8BA979D64ACEL, 0xA3C827DCD51D21EDL);

    private final Context context;
    private final SharedPreferences preferences;

    public LicenseManager(Context context) {
        this.context = context.getApplicationContext();
        preferences = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureInstallTimestamp();
    }

    public LicenseState getLicenseState() {
        long now = System.currentTimeMillis();
        long maxSeen = preferences.getLong(MAX_SEEN_TIMESTAMP, 0L);
        boolean clockTampered = maxSeen > 0L && now < maxSeen - CLOCK_TOLERANCE_MILLIS;
        if (!clockTampered && now > maxSeen) {
            preferences.edit().putLong(MAX_SEEN_TIMESTAMP, now).apply();
        }
        long expireAt = preferences.getLong(LICENSE_EXPIRE_AT, 0L);
        int type = preferences.getInt(LICENSE_TYPE, 0);
        LicenseState state = new LicenseState();
        state.deviceCode = formatDeviceCode(getRawDeviceId());
        state.rawDeviceId = getRawDeviceId();
        state.firstInstallAt = preferences.getLong(FIRST_INSTALL_AT, now);
        state.trialExpireAt = state.firstInstallAt + DEFAULT_TRIAL_MINUTES * MINUTE_MILLIS;
        state.licenseExpireAt = expireAt;
        state.clockTampered = clockTampered;
        state.publicKeyConfigured = isPublicKeyConfigured();
        state.permanent = type == 2;
        state.activated = state.permanent || (type == 1 && expireAt > now);
        if (state.clockTampered) {
            state.status = "clockTampered";
        } else if (state.permanent) {
            state.status = "permanent";
        } else if (state.activated) {
            state.status = "licensed";
        } else if (now < state.trialExpireAt) {
            state.status = "trial";
        } else {
            state.status = "expired";
        }
        state.readOnly = !state.activated && !("trial".equals(state.status));
        state.remainingDays = state.readOnly ? 0 : (int) Math.max(0L,
                ((state.permanent ? Long.MAX_VALUE : (state.activated ? expireAt : state.trialExpireAt)) - now + DAY_MILLIS - 1) / DAY_MILLIS);
        state.remainingMinutes = state.readOnly ? 0 : (int) Math.max(0L,
                ((state.permanent ? Long.MAX_VALUE : (state.activated ? expireAt : state.trialExpireAt)) - now + MINUTE_MILLIS - 1) / MINUTE_MILLIS);
        return state;
    }

    public void requireActiveWriteAccess() {
        LicenseState state = getLicenseState();
        if (state.clockTampered || state.readOnly) {
            throw new IllegalStateException("试用期已结束，当前为只读模式，请输入激活码解锁全部功能");
        }
    }

    public ActivationResult activate(String code) {
        String normalized = code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase();
        if (!normalized.startsWith("BF1")) {
            throw new IllegalArgumentException("激活码格式无效");
        }
        String encodedText = normalized.substring(3);
        if (encodedText.length() != 114) {
            throw new IllegalArgumentException("激活码长度无效");
        }
        if (!isPublicKeyConfigured()) {
            throw new IllegalStateException("尚未配置授权公钥，请先替换 LicenseManager.PUBLIC_KEY_BASE64");
        }
        byte[] encoded = decodeBase32(encodedText);
        if (encoded.length != 71) {
            throw new IllegalArgumentException("激活码长度无效");
        }
        byte[] payload = new byte[7];
        byte[] signature = new byte[64];
        System.arraycopy(encoded, 0, payload, 0, payload.length);
        System.arraycopy(encoded, payload.length, signature, 0, signature.length);
        verifySignature(payload, signature);
        int type = payload[0] & 0xff;
        long expireAt = ((payload[1] & 0xffL) << 24)
                | ((payload[2] & 0xffL) << 16)
                | ((payload[3] & 0xffL) << 8)
                | (payload[4] & 0xffL);
        expireAt *= 1000L;
        if (type != 1 && type != 2) throw new IllegalArgumentException("激活码类型无效");
        if (type == 1 && expireAt <= System.currentTimeMillis()) {
            throw new IllegalArgumentException("激活码已过期");
        }
        // 最后一次验签成功的激活码始终作为当前授权，不保留旧永久授权优先级。
        preferences.edit()
                .putInt(LICENSE_TYPE, type)
                .putLong(LICENSE_EXPIRE_AT, expireAt)
                .putString(ACTIVATION_CODE, normalized)
                .apply();
        ActivationResult result = new ActivationResult();
        result.state = getLicenseState();
        result.message = result.state.permanent ? "永久激活成功" : "限时激活成功";
        return result;
    }

    private void verifySignature(byte[] payload, byte[] p1363) {
        try {
            byte[] publicKeyBytes = Base64.decode(PUBLIC_KEY_BASE64, Base64.DEFAULT);
            PublicKey publicKey = KeyFactory.getInstance("EC")
                    .generatePublic(new X509EncodedKeySpec(publicKeyBytes));
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(publicKey);
            verifier.update(getRawDeviceId().getBytes(StandardCharsets.UTF_8));
            verifier.update(payload);
            if (!verifier.verify(ieeeP1363ToDer(p1363))) throw new IllegalArgumentException("激活码签名校验失败");
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalArgumentException("激活码公钥配置无效");
        }
    }

    public static byte[] ieeeP1363ToDer(byte[] p1363) {
        if (p1363 == null || p1363.length != 64) throw new IllegalArgumentException("签名长度无效");
        byte[] r = derInteger(p1363, 0);
        byte[] s = derInteger(p1363, 32);
        int bodyLength = 2 + r.length + 2 + s.length;
        byte[] result = new byte[2 + bodyLength];
        result[0] = 0x30;
        result[1] = (byte) bodyLength;
        int offset = 2;
        result[offset++] = 0x02;
        result[offset++] = (byte) r.length;
        System.arraycopy(r, 0, result, offset, r.length);
        offset += r.length;
        result[offset++] = 0x02;
        result[offset++] = (byte) s.length;
        System.arraycopy(s, 0, result, offset, s.length);
        return result;
    }

    private static byte[] derInteger(byte[] source, int offset) {
        int start = offset;
        while (start < offset + 31 && source[start] == 0) start++;
        int length = offset + 32 - start;
        boolean needsPrefix = (source[start] & 0x80) != 0;
        byte[] value = new byte[length + (needsPrefix ? 1 : 0)];
        if (needsPrefix) System.arraycopy(source, start, value, 1, length);
        else System.arraycopy(source, start, value, 0, length);
        return value;
    }

    private static byte[] decodeBase32(String value) {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        int buffer = 0;
        int bits = 0;
        for (int i = 0; i < value.length(); i++) {
            int digit = BASE32_ALPHABET.indexOf(value.charAt(i));
            if (digit < 0) throw new IllegalArgumentException("激活码包含无效字符");
            buffer = (buffer << 5) | digit;
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                output.write((buffer >> bits) & 0xff);
            }
        }
        return output.toByteArray();
    }

    private void ensureInstallTimestamp() {
        if (preferences.contains(FIRST_INSTALL_AT)) return;
        long now = System.currentTimeMillis();
        preferences.edit().putLong(FIRST_INSTALL_AT, now).putLong(MAX_SEEN_TIMESTAMP, now).apply();
    }

    private String getRawDeviceId() {
        byte[] stableIdentity = readWidevineDeviceId();
        if (stableIdentity == null || stableIdentity.length == 0) {
            String androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (androidId == null || androidId.trim().length() == 0
                    || "9774d56d682e549c".equalsIgnoreCase(androidId.trim())) {
                androidId = "";
            }
            String hardwareFingerprint = Build.BOARD + "|" + Build.BRAND + "|" + Build.DEVICE + "|"
                    + Build.HARDWARE + "|" + Build.MANUFACTURER + "|" + Build.MODEL + "|" + Build.PRODUCT;
            stableIdentity = (androidId + "|" + hardwareFingerprint).getBytes(StandardCharsets.UTF_8);
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(stableIdentity);
            StringBuilder result = new StringBuilder();
            for (byte item : digest) result.append(String.format("%02X", item));
            return result.substring(0, 12);
        } catch (Exception exception) {
            throw new IllegalStateException("无法生成设备码", exception);
        }
    }

    private byte[] readWidevineDeviceId() {
        MediaDrm mediaDrm = null;
        try {
            mediaDrm = new MediaDrm(WIDEVINE_UUID);
            byte[] deviceId = mediaDrm.getPropertyByteArray(MediaDrm.PROPERTY_DEVICE_UNIQUE_ID);
            return deviceId == null || deviceId.length == 0 ? null : deviceId;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (mediaDrm != null) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        mediaDrm.close();
                    } else {
                        mediaDrm.release();
                    }
                } catch (Exception ignored) {
                    // 某些设备的 DRM 实现可能不支持释放调用，忽略释放异常即可。
                }
            }
        }
    }

    private String formatDeviceCode(String raw) {
        return raw.substring(0, 4) + "-" + raw.substring(4, 8) + "-" + raw.substring(8, 12);
    }

    private boolean isPublicKeyConfigured() {
        return PUBLIC_KEY_BASE64.length() > 20 && !PUBLIC_KEY_BASE64.startsWith("REPLACE_WITH");
    }

    public static class LicenseState {
        public String status;
        public String deviceCode;
        public String rawDeviceId;
        public long firstInstallAt;
        public long trialExpireAt;
        public long licenseExpireAt;
        public int remainingDays;
        public int remainingMinutes;
        public boolean activated;
        public boolean permanent;
        public boolean readOnly;
        public boolean clockTampered;
        public boolean publicKeyConfigured;
    }

    public static class ActivationResult {
        public String message;
        public LicenseState state;
    }
}
