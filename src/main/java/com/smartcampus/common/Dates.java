package com.smartcampus.common;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Formats de date en français pour les messages envoyés aux utilisateurs. */
public final class Dates {

    private static final DateTimeFormatter JOUR_HEURE =
            DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH:mm", Locale.FRENCH);
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm", Locale.FRENCH);

    private Dates() {
    }

    /** « lundi 1 décembre à 10:00 » */
    public static String jourHeure(LocalDateTime date) {
        return JOUR_HEURE.format(date);
    }

    /** « lundi 1 décembre de 10:00 à 12:00 » */
    public static String creneau(LocalDateTime debut, LocalDateTime fin) {
        return jourHeure(debut).replace(" à ", " de ") + " à " + HEURE.format(fin);
    }
}
