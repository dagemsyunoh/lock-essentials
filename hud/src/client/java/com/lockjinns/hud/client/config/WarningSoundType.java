package com.lockjinns.hud.client.config;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

public enum WarningSoundType {
    BELL("Bell (Chime)", SoundEvents.NOTE_BLOCK_BELL.value()),
    CHIME("Ice Chime", SoundEvents.NOTE_BLOCK_CHIME.value()),
    HARP("Harp / Piano", SoundEvents.NOTE_BLOCK_HARP.value()),
    PLING("Electric Piano (Pling)", SoundEvents.NOTE_BLOCK_PLING.value()),
    BIT("8-Bit Square", SoundEvents.NOTE_BLOCK_BIT.value()),
    XYLOPHONE("Xylophone", SoundEvents.NOTE_BLOCK_XYLOPHONE.value()),
    IRON_XYLOPHONE("Vibraphone", SoundEvents.NOTE_BLOCK_IRON_XYLOPHONE.value()),
    COW_BELL("Cow Bell", SoundEvents.NOTE_BLOCK_COW_BELL.value()),
    FLUTE("Flute", SoundEvents.NOTE_BLOCK_FLUTE.value()),
    GUITAR("Guitar", SoundEvents.NOTE_BLOCK_GUITAR.value()),
    BANJO("Banjo", SoundEvents.NOTE_BLOCK_BANJO.value()),
    DIDGERIDOO("Didgeridoo", SoundEvents.NOTE_BLOCK_DIDGERIDOO.value()),
    SNARE("Snare Drum", SoundEvents.NOTE_BLOCK_SNARE.value()),
    HAT("Hi-Hat", SoundEvents.NOTE_BLOCK_HAT.value()),
    BASEDRUM("Bass Drum", SoundEvents.NOTE_BLOCK_BASEDRUM.value()),
    BASS("Bass", SoundEvents.NOTE_BLOCK_BASS.value());

    private final String displayName;
    private final SoundEvent soundEvent;

    WarningSoundType(String displayName, SoundEvent soundEvent) {
        this.displayName = displayName;
        this.soundEvent = soundEvent;
    }

    public String getDisplayName() {
        return displayName;
    }

    public SoundEvent getSoundEvent() {
        return soundEvent;
    }
}
