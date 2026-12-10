package dev.phonecall.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class PhoneCallClient implements ClientModInitializer {
    public static final String MOD_ID = "phonecall";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static KeyMapping openKey;
    private static KeyMapping acceptKey;
    private static KeyMapping declineKey;
    private static KeyMapping pinKey;

    /** Клавиша «закрепить телефон» (по умолчанию J). */
    static KeyMapping pinKey() {
        return pinKey;
    }
    private static int tickCount = 0;

    private static final class Pending {
        int ticks;
        final String cmd;

        Pending(int ticks, String cmd) {
            this.ticks = ticks;
            this.cmd = cmd;
        }
    }

    private static final List<Pending> QUEUE = new ArrayList<>();

    /** Отправить команду (без слеша) через delayTicks тиков: аддону нужно время между create и invite. */
    static void schedule(String command, int delayTicks) {
        if (DevTest.solo() && command.startsWith("groups")) return; // звонок самому себе: голосовых групп нет
        QUEUE.add(new Pending(delayTicks, command));
    }

    /**
     * Отменить ещё не отправленные «/groups invite»: nick == null отменяет все (звонок завершён),
     * иначе только приглашение этому игроку (сервер ответил, что он не в сети или занят).
     * Иначе приглашение уходит после «/groups leave», и аддон пишет «нужно быть в группе».
     */
    static void cancelInvites(String nick) {
        String prefix = "groups invite ";
        QUEUE.removeIf(p -> p.cmd.startsWith(prefix)
                && (nick == null || p.cmd.substring(prefix.length()).trim().equalsIgnoreCase(nick)));
    }

    @Override
    public void onInitializeClient() {
        Settings.ensureLoaded();

        // каналы плагина PhoneCallVideo: звонки и видео
        PayloadTypeRegistry.serverboundPlay().register(CallPacket.TYPE, CallPacket.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CallPacket.TYPE, CallPacket.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(VideoPacket.TYPE, VideoPacket.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VideoPacket.TYPE, VideoPacket.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(CallPacket.TYPE,
                (payload, context) -> CallSync.onPacket(payload.data()));
        ClientPlayNetworking.registerGlobalReceiver(VideoPacket.TYPE,
                (payload, context) -> VideoLink.onPacket(payload.data()));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(PhoneCallClient::leaveServer));

        // кадр для видео снимается сразу после мира: без руки, прицела и интерфейса
        LevelRenderEvents.END_MAIN.register(context -> VideoLink.onWorldRendered());

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.phonecall.open",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_K,
                category));
        acceptKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.phonecall.accept",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_Y,
                category));
        declineKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.phonecall.decline",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_N,
                category));

        pinKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.phonecall.pin",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_J,
                category));

        // ходьба с открытым меню телефона: клавиши движения в начале тика, до движения игрока
        ClientTickEvents.START_CLIENT_TICK.register(PhonePin::tickWalk);

        // браузер (Chromium) закрываем вместе с игрой
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> WebBrowser.shutdown());

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (acceptKey.consumeClick()) {
                if (Incoming.pending() != null) {
                    Incoming.accept();
                    if (client.gui.screen() instanceof PhoneScreen) client.gui.setScreen(PhoneScreen.onCall());
                }
            }
            while (declineKey.consumeClick()) Incoming.decline();
            while (pinKey.consumeClick()) {
                if (client.player != null && client.gui.screen() == null) PhonePin.toggle();
            }
            while (openKey.consumeClick()) {
                if (client.player != null && client.gui.screen() == null) {
                    client.gui.setScreen(new PhoneScreen());
                }
            }
            if (client.player == null) {
                if (!QUEUE.isEmpty() || CallState.active()) leaveServer();
                return;
            }
            tickCount++;
            if (tickCount % 10 == 0) Faces.refresh();
            if (tickCount % 20 == 0) CallState.tick();
            CallSync.tick();
            VideoLink.tick();
            PhonePose.tick();
            PhoneDisplay.tick();
            DevTest.tick(client);
            Sounds.tick();
            WebBrowser.tick();
            PhoneLook.tick(client);

            Iterator<Pending> it = QUEUE.iterator();
            while (it.hasNext()) {
                Pending p = it.next();
                if (--p.ticks <= 0) {
                    client.player.connection.sendCommand(p.cmd);
                    it.remove();
                }
            }
        });

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) ChatWatcher.onMessage(message);
        });

        // телефон в руке у игроков с включённой камерой
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                @SuppressWarnings("unchecked")
                RenderLayerParent<AvatarRenderState, PlayerModel> parent = (RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) avatar;
                helper.register(new PhoneLayer(parent));
            }
        });

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(MOD_ID, "call_hud"),
                CallHud::render);

        // закреплённый телефон: экран телефона рисуется последним элементом HUD (уходит на 3D-телефон)
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "pinned_phone"), PhonePin::renderHud);

        LOGGER.info("PhoneCall client loaded (press K in game)");
    }

    /** Выход с сервера: всё сбрасываем без записи «пропущенных». */
    private static void leaveServer() {
        QUEUE.clear();
        if (CallState.active()) CallState.end();
        Incoming.reset();
        CallSync.reset();
        VideoLink.reset();
        Toast.clear();
        if (Minecraft.getInstance().gui.screen() instanceof PhoneScreen) Minecraft.getInstance().gui.setScreen(null);
    }
}
