package com.lalocf.cubehost.skins;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.cloudburstmc.protocol.bedrock.data.skin.AnimatedTextureType;
import org.cloudburstmc.protocol.bedrock.data.skin.AnimationData;
import org.cloudburstmc.protocol.bedrock.data.skin.AnimationExpressionType;
import org.cloudburstmc.protocol.bedrock.data.skin.ImageData;
import org.cloudburstmc.protocol.bedrock.data.skin.PersonaPieceData;
import org.cloudburstmc.protocol.bedrock.data.skin.PersonaPieceTintData;
import org.cloudburstmc.protocol.bedrock.data.skin.SerializedSkin;
import org.cloudburstmc.protocol.bedrock.packet.PlayerListPacket;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.GeyserImpl;
import org.geysermc.geyser.api.event.bedrock.SessionDisconnectEvent;
import org.geysermc.geyser.api.event.bedrock.SessionLoginEvent;
import org.geysermc.geyser.api.event.bedrock.SessionSkinApplyEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserShutdownEvent;
import org.geysermc.geyser.api.extension.Extension;
import org.geysermc.geyser.entity.type.player.PlayerEntity;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.util.PlayerListUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * CubeHost Skins: hace que los jugadores de Bedrock se vean entre ellos con su skin original, incluidas las del
 * Creador de personajes (ropa, peinados, accesorios). Geyser normalmente pasa las skins por Java, donde se pierden
 * los accesorios; aquí se reenvía directamente la skin que mandó el juego de Bedrock, como hace un servidor de Bedrock.
 *
 * También guarda una vista previa de cada skin en skins/ para que la app CubeHost la muestre.
 */
public class CubeHostSkins implements Extension {

    /** La skin que mandó cada jugador al entrar. */
    private static final class Stored {
        final SerializedSkin skin;
        final boolean persona;
        final int hash;
        final String name;

        Stored(SerializedSkin skin, boolean persona, int hash, String name) {
            this.skin = skin;
            this.persona = persona;
            this.hash = hash;
            this.name = name;
        }
    }

    private final Map<GeyserSession, Stored> skins = new ConcurrentHashMap<>();
    /** Por cada jugador que mira: qué skin ya se le mandó de cada entidad (id de entidad → hash). */
    private final Map<GeyserSession, Map<Long, Integer>> sent = new ConcurrentHashMap<>();
    /** No reenviar antes de esta hora (para dejar que Geyser termine de mandar la suya primero). */
    private final Map<GeyserSession, Map<UUID, Long>> holdUntil = new ConcurrentHashMap<>();
    private ScheduledExecutorService timer;
    private volatile String mode = "all"; // all | persona | off
    private volatile long configStamp = -1;

    @Subscribe
    public void onPostInit(GeyserPostInitializeEvent event) {
        try {
            Files.createDirectories(dataFolder().resolve("skins"));
        } catch (IOException ignored) {
        }
        readConfig();
        timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "CubeHostSkins");
            t.setDaemon(true);
            return t;
        });
        timer.scheduleWithFixedDelay(this::tick, 2, 1, TimeUnit.SECONDS);
        logger().info("CubeHost Skins activo (modo: " + mode + "). Las skins de Bedrock se reenvían tal cual, con accesorios.");
    }

    @Subscribe
    public void onShutdown(GeyserShutdownEvent event) {
        if (timer != null) timer.shutdownNow();
    }

    @Subscribe
    public void onLogin(SessionLoginEvent event) {
        try {
            GeyserSession session = (GeyserSession) event.connection();
            String jwt = session.getClientData().getOriginalString();
            if (jwt == null) {
                logger().warning("No llegaron los datos de skin de " + session.bedrockUsername());
                return;
            }
            String[] parts = jwt.split("\\.");
            String payload = new String(Base64.getUrlDecoder().decode(pad(parts.length > 1 ? parts[1] : parts[0])), StandardCharsets.UTF_8);
            JsonObject c = JsonParser.parseString(payload).getAsJsonObject();
            SerializedSkin skin = build(c, session);
            boolean persona = bool(c, "PersonaSkin");
            int hash = (str(c, "SkinId") + "|" + str(c, "SkinData").hashCode() + "|" + str(c, "CapeId") + "|" + c.get("PersonaPieces")).hashCode();
            skins.put(session, new Stored(skin, persona, hash, session.bedrockUsername()));
            savePreview(session, c, skin, persona);
            logger().info("Skin de " + session.bedrockUsername() + ": " + (persona ? "del Creador de personajes (" + skin.getPersonaPieces().size() + " piezas)" : "clásica")
                + " " + skin.getSkinData().getWidth() + "x" + skin.getSkinData().getHeight());
        } catch (Throwable t) {
            logger().error("No se pudo leer la skin de un jugador: " + t, t);
        }
    }

    @Subscribe
    public void onSkinApply(SessionSkinApplyEvent event) {
        // Geyser va a mandar su versión de la skin; la nuestra va después.
        try {
            GeyserSession viewer = (GeyserSession) event.connection();
            holdUntil.computeIfAbsent(viewer, k -> new ConcurrentHashMap<>()).put(event.uuid(), System.currentTimeMillis() + 700);
            Map<Long, Integer> s = sent.get(viewer);
            if (s != null) s.clear();
        } catch (Throwable ignored) {
        }
    }

    @Subscribe
    public void onDisconnect(SessionDisconnectEvent event) {
        GeyserSession s = (GeyserSession) event.connection();
        skins.remove(s);
        sent.remove(s);
        holdUntil.remove(s);
    }

    // ------------------------------------------------------------------

    private void tick() {
        try {
            readConfig();
            Path trigger = dataFolder().resolve("refresh");
            if (Files.exists(trigger)) {
                Files.deleteIfExists(trigger);
                sent.clear();
                logger().info("Reenviando todas las skins…");
            }
            if (mode.equals("off")) return;
            for (GeyserSession viewer : GeyserImpl.getInstance().onlineConnections()) {
                if (viewer.isClosed()) continue;
                viewer.ensureInEventLoop(() -> updateViewer(viewer));
            }
        } catch (Throwable t) {
            logger().error("CubeHost Skins: " + t, t);
        }
    }

    private boolean wanted(Stored st) {
        return st != null && (mode.equals("all") || (mode.equals("persona") && st.persona));
    }

    private void updateViewer(GeyserSession viewer) {
        try {
            if (viewer.getPlayerEntity() == null) return;
            Map<Long, Integer> done = sent.computeIfAbsent(viewer, k -> new ConcurrentHashMap<>());
            Map<UUID, Long> hold = holdUntil.getOrDefault(viewer, Collections.emptyMap());
            long now = System.currentTimeMillis();
            List<PlayerEntity> targets = new ArrayList<>();
            viewer.getEntityCache().forEachPlayerEntity(targets::add);
            targets.add(viewer.getPlayerEntity());
            for (PlayerEntity p : targets) {
                if (p == null || p.uuid() == null) continue;
                GeyserSession owner = p == viewer.getPlayerEntity() ? viewer : GeyserImpl.getInstance().connectionByUuid(p.uuid());
                Stored st = owner == null ? null : skins.get(owner);
                if (!wanted(st)) continue;
                Long until = hold.get(p.uuid());
                if (until != null && until > now) continue;
                Integer prev = done.get(p.geyserId());
                if (prev != null && prev == st.hash) continue;
                PlayerListPacket.Entry entry = PlayerListUtils.buildEntryManually(viewer, p.uuid(), p.getUsername(), p.geyserId(), st.skin);
                PlayerListUtils.sendSkinUsingPlayerList(viewer, entry, p, p.isListed());
                done.put(p.geyserId(), st.hash);
            }
        } catch (Throwable t) {
            logger().error("CubeHost Skins (" + viewer.bedrockUsername() + "): " + t, t);
        }
    }

    // ------------------------------------------------------------------

    private SerializedSkin build(JsonObject c, GeyserSession session) {
        ImageData skinData = ImageData.of(integer(c, "SkinImageWidth"), integer(c, "SkinImageHeight"), b64(c, "SkinData"));
        byte[] cape = b64(c, "CapeData");
        ImageData capeData = cape.length == 0 ? ImageData.EMPTY : ImageData.of(integer(c, "CapeImageWidth"), integer(c, "CapeImageHeight"), cape);

        List<AnimationData> animations = new ArrayList<>();
        for (JsonElement e : array(c, "AnimatedImageData")) {
            JsonObject a = e.getAsJsonObject();
            AnimatedTextureType[] types = AnimatedTextureType.values();
            AnimationExpressionType[] exprs = AnimationExpressionType.values();
            int type = integer(a, "Type");
            int expr = integer(a, "AnimationExpression");
            animations.add(new AnimationData(
                ImageData.of(integer(a, "ImageWidth"), integer(a, "ImageHeight"), b64(a, "Image")),
                types[Math.max(0, Math.min(type, types.length - 1))],
                a.has("Frames") ? a.get("Frames").getAsFloat() : 1f,
                exprs[Math.max(0, Math.min(expr, exprs.length - 1))]));
        }

        List<PersonaPieceData> pieces = new ArrayList<>();
        for (JsonElement e : array(c, "PersonaPieces")) {
            JsonObject p = e.getAsJsonObject();
            try {
                pieces.add(new PersonaPieceData(str(p, "PieceId"), str(p, "PieceType"), str(p, "PackId"), bool(p, "IsDefault"), str(p, "ProductId")));
            } catch (Exception ex) {
                logger().debug("Pieza ignorada: " + p);
            }
        }
        List<PersonaPieceTintData> tints = new ArrayList<>();
        for (JsonElement e : array(c, "PieceTintColors")) {
            JsonObject t = e.getAsJsonObject();
            List<String> colors = new ArrayList<>();
            for (JsonElement col : array(t, "Colors")) colors.add(col.getAsString());
            try {
                tints.add(new PersonaPieceTintData(str(t, "PieceType"), colors));
            } catch (Exception ex) {
                logger().debug("Color ignorado: " + t);
            }
        }

        String skinId = str(c, "SkinId");
        String capeId = str(c, "CapeId");
        SerializedSkin.Builder b = SerializedSkin.builder()
            .skinId(skinId)
            .playFabId(str(c, "PlayFabId"))
            .skinResourcePatch(b64str(c, "SkinResourcePatch"))
            .skinData(skinData)
            .animations(animations)
            .capeData(capeData)
            .geometryData(b64str(c, "SkinGeometryData"))
            .geometryDataEngineVersion(c.has("SkinGeometryDataEngineVersion") ? b64str(c, "SkinGeometryDataEngineVersion") : session.getClientData().getGameVersion())
            .animationData(b64str(c, "SkinAnimationData"))
            .premium(bool(c, "PremiumSkin"))
            .persona(bool(c, "PersonaSkin"))
            .capeOnClassic(bool(c, "CapeOnClassicSkin"))
            .primaryUser(true)
            .capeId(capeId)
            .fullSkinId(skinId + capeId)
            .armSize(c.has("ArmSize") && !str(c, "ArmSize").isEmpty() ? str(c, "ArmSize") : "wide")
            .personaPieces(pieces)
            .tintColors(tints)
            .overridingPlayerAppearance(!c.has("OverrideSkin") || bool(c, "OverrideSkin"))
            .trusted(true);
        String skinColor = str(c, "SkinColor");
        if (!skinColor.isEmpty()) b.skinColor(skinColor);
        return b.build();
    }

    private void savePreview(GeyserSession session, JsonObject c, SerializedSkin skin, boolean persona) {
        try {
            String safe = session.bedrockUsername().replaceAll("[^A-Za-z0-9_.-]", "_");
            Path dir = dataFolder().resolve("skins");
            Files.createDirectories(dir);
            ImageData img = skin.getSkinData();
            if (img.getWidth() > 0 && img.getHeight() > 0 && img.getImage().length == img.getWidth() * img.getHeight() * 4) {
                Files.write(dir.resolve(safe + ".png"), png(img.getWidth(), img.getHeight(), img.getImage()));
            }
            JsonObject info = new JsonObject();
            info.addProperty("name", session.bedrockUsername());
            info.addProperty("xuid", session.xuid());
            info.addProperty("persona", persona);
            info.addProperty("pieces", skin.getPersonaPieces().size());
            info.addProperty("width", img.getWidth());
            info.addProperty("height", img.getHeight());
            info.addProperty("arm", skin.getArmSize());
            info.addProperty("cape", !skin.getCapeData().equals(ImageData.EMPTY));
            info.addProperty("animated", !skin.getAnimations().isEmpty());
            info.addProperty("time", System.currentTimeMillis());
            Files.writeString(dir.resolve(safe + ".json"), info.toString());
        } catch (Throwable t) {
            logger().debug("Vista previa no guardada: " + t);
        }
    }

    private void readConfig() {
        try {
            Path f = dataFolder().resolve("config.properties");
            if (!Files.exists(f)) {
                Files.createDirectories(f.getParent());
                Files.writeString(f, "# all = todas las skins de Bedrock se reenvían tal cual\n# persona = solo las del Creador de personajes\n# off = apagado\nmode=all\n");
            }
            long stamp = Files.getLastModifiedTime(f).toMillis();
            if (stamp == configStamp) return;
            configStamp = stamp;
            Properties p = new Properties();
            try (var in = Files.newInputStream(f)) {
                p.load(in);
            }
            String m = p.getProperty("mode", "all").trim().toLowerCase();
            if (!m.equals(mode)) {
                mode = m.equals("persona") || m.equals("off") ? m : "all";
                sent.clear();
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ utilidades

    private static String pad(String s) {
        int m = s.length() % 4;
        return m == 0 ? s : s + "====".substring(m);
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private static int integer(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? 0 : e.getAsInt();
    }

    private static boolean bool(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }

    private static JsonArray array(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    private static byte[] b64(JsonObject o, String k) {
        String s = str(o, k);
        if (s.isEmpty()) return new byte[0];
        try {
            return Base64.getDecoder().decode(s);
        } catch (IllegalArgumentException e) {
            return Base64.getUrlDecoder().decode(pad(s));
        }
    }

    private static String b64str(JsonObject o, String k) {
        return new String(b64(o, k), StandardCharsets.UTF_8);
    }

    /** PNG RGBA mínimo, sin AWT (en Android no siempre está). */
    private static byte[] png(int w, int h, byte[] rgba) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DeflaterOutputStream z = new DeflaterOutputStream(raw, new Deflater(6))) {
            for (int y = 0; y < h; y++) {
                z.write(0);
                z.write(rgba, y * w * 4, w * 4);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'});
        byte[] ihdr = new byte[13];
        putInt(ihdr, 0, w);
        putInt(ihdr, 4, h);
        ihdr[8] = 8;
        ihdr[9] = 6;
        chunk(out, "IHDR", ihdr);
        chunk(out, "IDAT", raw.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        byte[] len = new byte[4];
        putInt(len, 0, data.length);
        out.write(len);
        byte[] t = type.getBytes(StandardCharsets.US_ASCII);
        out.write(t);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        byte[] c = new byte[4];
        putInt(c, 0, (int) crc.getValue());
        out.write(c);
    }

    private static void putInt(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24);
        b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8);
        b[off + 3] = (byte) v;
    }
}
