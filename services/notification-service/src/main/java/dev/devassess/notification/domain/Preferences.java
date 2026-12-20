package dev.devassess.notification.domain;

import java.util.List;

/** @param disabledTypes no emails for these types; on the page they still appear */
public record Preferences(boolean emailEnabled, List<String> disabledTypes) {
}
