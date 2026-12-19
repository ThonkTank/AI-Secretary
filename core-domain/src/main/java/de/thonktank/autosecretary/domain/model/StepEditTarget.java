package de.thonktank.autosecretary.domain.model;

/** An execution without its reusable source still supports a note-only edit. */
public sealed interface StepEditTarget permits EditableStep, StepNote { }
