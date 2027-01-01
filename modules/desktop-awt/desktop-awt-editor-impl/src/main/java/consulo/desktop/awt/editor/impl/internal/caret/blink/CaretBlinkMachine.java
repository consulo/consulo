// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.desktop.awt.editor.impl.internal.caret.blink;

import consulo.desktop.awt.editor.impl.internal.caret.model.CaretTick;

public final class CaretBlinkMachine {
    public static final CaretBlinkMachine DORMANT = new CaretBlinkMachine(CaretBlinkPhase.DORMANT);

    private final CaretBlinkPhase myPhase;

    private CaretBlinkMachine(CaretBlinkPhase phase) {
        myPhase = phase;
    }

    public record Advance(CaretBlinkMachine machine, CaretBlinkStep step) {
    }

    public CaretBlinkMachine start() {
        return new CaretBlinkMachine(CaretBlinkPhase.AWAKE);
    }

    public CaretBlinkMachine stop() {
        return DORMANT;
    }

    /**
     * Restarts the blink from a fully opaque caret, unless blinking is stopped altogether.
     */
    public CaretBlinkMachine restart() {
        return myPhase == CaretBlinkPhase.DORMANT ? this : start();
    }

    public Advance advance(CaretTick tick) {
        CaretBlinkPhase advancedPhase = myPhase.advance(tick);
        return new Advance(new CaretBlinkMachine(advancedPhase), advancedPhase.step(tick));
    }
}
