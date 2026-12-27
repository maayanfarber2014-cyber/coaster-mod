package dev.coaster;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Control window: every action has a button and a keyboard letter. Client only. */
final class KeyScreen extends Screen {
    private static final String[][] ACTIONS = {
        {"S - הפעלה + מספר", "start"}, {"X - עצירה", "stop"}, {"R - איפוס", "reset"}, {"E - עצירת חירום", "estop"},
        {"T - בדיקה", "test"}, {"P - מצב המתקן", "status"}, {"M - תחזוקה", "maintenance"}, {"B - עריכת מסלול", "edit"}
    };
    private static final int[] KEYS = {
        InputConstants.KEY_S, InputConstants.KEY_X, InputConstants.KEY_R, InputConstants.KEY_E,
        InputConstants.KEY_T, InputConstants.KEY_P, InputConstants.KEY_M, InputConstants.KEY_B
    };
    private static final int[] NUMBERS = {
        InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4, InputConstants.KEY_5
    };

    private Button hint;
    private boolean starting; // S was pressed, waiting for the number of laps

    KeyScreen() {
        super(Component.literal("לוח בקרה"));
    }

    @Override
    protected void init() {
        int left = width / 2 - 155;
        int top = height / 2 - 75;
        for (int i = 0; i < ACTIONS.length; i++) {
            String command = ACTIONS[i][1];
            addRenderableWidget(Button.builder(Component.literal(ACTIONS[i][0]), button -> choose(command))
                    .bounds(left + (i % 2) * 160, top + (i / 2) * 24, 150, 20).build());
        }
        hint = addRenderableWidget(Button.builder(Component.literal("להפעלה: S ואז מספר סיבובים"), button -> { })
                .bounds(left, top + 102, 310, 20).build());
        for (int n = 1; n <= 5; n++) {
            int laps = n;
            addRenderableWidget(Button.builder(Component.literal(Integer.toString(n)), button -> go(laps))
                    .bounds(left + (n - 1) * 63, top + 126, 58, 20).build());
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        for (int i = 0; i < KEYS.length; i++) {
            if (event.key() == KEYS[i]) {
                choose(ACTIONS[i][1]);
                return true;
            }
        }
        for (int i = 0; i < NUMBERS.length; i++) {
            if (event.key() == NUMBERS[i]) {
                go(i + 1);
                return true;
            }
        }
        return super.keyPressed(event); // Esc closes the window
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void choose(String action) {
        if (action.equals("start")) {
            starting = true;
            hint.setMessage(Component.literal("עכשיו בחר כמה סיבובים: 1-5"));
            return;
        }
        send(action);
        onClose();
    }

    /** A number after S sets the laps and starts the ride right away. */
    private void go(int laps) {
        if (!starting) return;
        send("laps " + laps);
        send("start");
        onClose();
    }

    private void send(String action) {
        Minecraft.getInstance().player.connection.sendCommand("coaster " + action);
    }
}
