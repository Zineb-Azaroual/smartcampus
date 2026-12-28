package com.smartcampus.ai;

import com.smartcampus.ai.AiContextDtos.ChatContext;
import com.smartcampus.ai.AiContextDtos.EquipmentAvailabilityData;
import com.smartcampus.ai.AiContextDtos.EquipmentReservationSummary;
import com.smartcampus.ai.AiContextDtos.EquipmentSummary;
import com.smartcampus.ai.AiContextDtos.MyReservationsData;
import com.smartcampus.ai.AiContextDtos.NextCourseData;
import com.smartcampus.ai.AiContextDtos.RoomAvailabilityData;
import com.smartcampus.ai.AiContextDtos.RoomReservationSummary;
import com.smartcampus.ai.AiContextDtos.RoomSummary;
import com.smartcampus.ai.AiContextDtos.TimetableData;
import com.smartcampus.ai.AiContextDtos.TimetableEntry;
import com.smartcampus.ai.intent.ChatIntent;
import com.smartcampus.ai.intent.ChatTextNormalizer;
import com.smartcampus.ai.intent.ParsedChatQuery;
import com.smartcampus.auth.CurrentUser;
import com.smartcampus.auth.Role;
import com.smartcampus.equipement.EquipementDtos.EquipementDto;
import com.smartcampus.equipement.EquipementDtos.ReservationEquipementDto;
import com.smartcampus.equipement.EquipementService;
import com.smartcampus.reservation.ReservationDtos.EmploiDuTempsDto;
import com.smartcampus.reservation.ReservationDtos.ReservationDto;
import com.smartcampus.reservation.ReservationService;
import com.smartcampus.room.RoomDtos.DepartementDto;
import com.smartcampus.room.RoomDtos.SalleDto;
import com.smartcampus.room.RoomService;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Construit un contexte minimal et autorisé à partir des services existants,
 * toujours avec le {@link CurrentUser} authentifié. Aucune écriture, aucun accès
 * direct aux repositories, aucune donnée personnelle inutile.
 */
@Component
public class ChatContextBuilder {

    private static final int MAX_RESERVATIONS = 20;
    private static final int MAX_TIMETABLE_ENTRIES = 50;
    private static final int MAX_EQUIPMENT_RESULTS = 50;
    private static final int MAX_ROOM_RESULTS = 100;

    private final ReservationService reservations;
    private final RoomService rooms;
    private final EquipementService equipements;
    private final Clock clock;

    public ChatContextBuilder(ReservationService reservations, RoomService rooms,
                              EquipementService equipements, Clock clock) {
        this.reservations = reservations;
        this.rooms = rooms;
        this.equipements = equipements;
        this.clock = clock;
    }

    public ChatContextResult nextCourse(CurrentUser user) {
        if (user.is(Role.ADMIN)) {
            return ChatContextResult.reply(
                    "La recherche du prochain cours n'est pas applicable aux comptes administrateurs. "
                            + "Cette information concerne les étudiants et les professeurs.");
        }
        Optional<ReservationDto> cours = reservations.prochainCours(user);
        if (cours.isEmpty()) {
            return ChatContextResult.reply(
                    "Aucun prochain cours confirmé n'a été trouvé pour votre profil.");
        }
        ReservationDto r = cours.get();
        NextCourseData data = new NextCourseData(r.salleCode(), r.debut(), r.fin(),
                r.type().name(), r.statut().name(), r.groupe());
        return ChatContextResult.of(context(ChatIntent.NEXT_COURSE, data));
    }

    public ChatContextResult roomAvailability(CurrentUser user, ParsedChatQuery query) {
        List<SalleDto> allRooms = rooms.salles(null, null, null, null, null);
        RoomCodeResult codeResult = resolveRoomCode(query.roomCodeHint(), allRooms, query.normalizedMessage());
        if (codeResult.error != null) {
            return ChatContextResult.reply(codeResult.error);
        }
        DepartmentResult departmentResult = resolveDepartment(query.departementHint(), query.normalizedMessage());
        if (departmentResult.error != null) {
            return ChatContextResult.reply(departmentResult.error);
        }

        DepartementDto departement = departmentResult.departement;
        Long departementId = departement == null ? null : departement.id();
        String departementNom = departement == null ? null : departement.nom();

        List<SalleDto> found = rooms.salles(query.roomType(), departementId, query.capaciteMin(),
                query.debut(), query.fin());
        if (codeResult.salle != null) {
            String target = ChatTextNormalizer.normalize(codeResult.salle.code());
            found = found.stream()
                    .filter(s -> ChatTextNormalizer.normalize(s.code()).equals(target))
                    .toList();
        }
        List<RoomSummary> summaries = found.stream()
                .limit(MAX_ROOM_RESULTS)
                .map(s -> new RoomSummary(s.code(), s.type().name(), s.capacite(),
                        s.departementNom(), Boolean.TRUE.equals(s.disponible())))
                .toList();
        RoomAvailabilityData data = new RoomAvailabilityData(
                query.debut(), query.fin(),
                query.roomType() == null ? null : query.roomType().name(),
                departementNom, query.capaciteMin(), summaries);
        return ChatContextResult.of(context(ChatIntent.ROOM_AVAILABILITY, data));
    }

    public ChatContextResult equipmentAvailability(CurrentUser user, ParsedChatQuery query) {
        // Toujours false, y compris pour un administrateur : le chatbot ne montre jamais l'inactif.
        List<EquipementDto> found = equipements.lister(query.equipmentCategory(),
                query.debut(), query.fin(), false);
        if (query.equipmentSearch() != null) {
            String hint = ChatTextNormalizer.normalize(query.equipmentSearch());
            List<EquipementDto> filtered = found.stream()
                    .filter(e -> matchesEquipment(e, hint))
                    .toList();
            if (filtered.isEmpty()) {
                return ChatContextResult.reply(
                        "Aucun équipement actif ne correspond à « " + query.equipmentSearch() + " ».");
            }
            found = filtered;
        }
        List<EquipmentSummary> summaries = found.stream()
                .limit(MAX_EQUIPMENT_RESULTS)
                .map(e -> new EquipmentSummary(e.code(), e.nom(), e.categorieLibelle(),
                        e.quantiteTotale(), e.quantiteDisponible(), e.disponible()))
                .toList();
        EquipmentAvailabilityData data = new EquipmentAvailabilityData(
                query.debut(), query.fin(),
                query.equipmentCategory() == null ? null : query.equipmentCategory().name(),
                query.equipmentSearch(), summaries);
        return ChatContextResult.of(context(ChatIntent.EQUIPMENT_AVAILABILITY, data));
    }

    public ChatContextResult myReservations(CurrentUser user) {
        List<RoomReservationSummary> roomSummaries = reservations.mesReservations(user).stream()
                .limit(MAX_RESERVATIONS)
                .map(r -> new RoomReservationSummary(r.salleCode(), r.debut(), r.fin(),
                        r.type().name(), r.statut().name(), r.groupe()))
                .toList();
        List<EquipmentReservationSummary> equipmentSummaries = equipements.mesReservations(user).stream()
                .limit(MAX_RESERVATIONS)
                .map(r -> new EquipmentReservationSummary(r.equipementCode(), r.equipementNom(),
                        r.quantite(), r.debut(), r.fin(), r.statut().name()))
                .toList();
        MyReservationsData data = new MyReservationsData(roomSummaries, equipmentSummaries);
        return ChatContextResult.of(context(ChatIntent.MY_RESERVATIONS, data));
    }

    public ChatContextResult timetable(CurrentUser user, ParsedChatQuery query) {
        LocalDate jour = query.dateReference() == null
                ? LocalDate.now(clock)
                : query.dateReference();
        EmploiDuTempsDto edt = reservations.emploiDuTemps(user, jour);
        List<TimetableEntry> entries = edt.creneaux().stream()
                .limit(MAX_TIMETABLE_ENTRIES)
                .map(r -> new TimetableEntry(r.salleCode(), r.debut(), r.fin(),
                        r.type().name(), r.statut().name(), r.groupe()))
                .toList();
        TimetableData data = new TimetableData(edt.lundi(), entries);
        return ChatContextResult.of(context(ChatIntent.MY_TIMETABLE, data));
    }

    private ChatContext context(ChatIntent intent, Object data) {
        return new ChatContext(intent.name(), LocalDateTime.now(clock), data);
    }

    // ---------------------------------------------------------------- résolution salles

    private record RoomCodeResult(SalleDto salle, String error) {
    }

    private RoomCodeResult resolveRoomCode(String hint, List<SalleDto> allRooms, String normalizedMessage) {
        if (hint != null) {
            String normHint = ChatTextNormalizer.normalize(hint);
            for (SalleDto salle : allRooms) {
                if (ChatTextNormalizer.normalize(salle.code()).equals(normHint)) {
                    return new RoomCodeResult(salle, null);
                }
            }
            return new RoomCodeResult(null,
                    "Je ne trouve pas de salle avec le code « " + hint + " ».");
        }
        List<SalleDto> matches = new ArrayList<>();
        for (SalleDto salle : allRooms) {
            String code = ChatTextNormalizer.normalize(salle.code());
            if (!code.isEmpty() && containsPhrase(normalizedMessage, code)) {
                matches.add(salle);
            }
        }
        if (matches.size() == 1) {
            return new RoomCodeResult(matches.get(0), null);
        }
        if (matches.size() > 1) {
            return new RoomCodeResult(null,
                    "Plusieurs salles sont mentionnées. Précisez une seule salle à la fois.");
        }
        return new RoomCodeResult(null, null);
    }

    private record DepartmentResult(DepartementDto departement, String error) {
    }

    private DepartmentResult resolveDepartment(String hint, String normalizedMessage) {
        List<DepartementDto> all = rooms.departements();
        List<DepartementDto> fullMatches = all.stream()
                .filter(d -> {
                    String nom = ChatTextNormalizer.normalize(d.nom());
                    return !nom.isEmpty() && containsPhrase(normalizedMessage, nom);
                })
                .toList();
        if (fullMatches.size() == 1) {
            return new DepartmentResult(fullMatches.get(0), null);
        }
        if (fullMatches.size() > 1) {
            return new DepartmentResult(null,
                    "Plusieurs départements correspondent à votre demande. Précisez lequel vous recherchez.");
        }
        if (hint != null) {
            String normHint = ChatTextNormalizer.normalize(hint);
            List<DepartementDto> hintMatches = all.stream()
                    .filter(d -> {
                        String nom = ChatTextNormalizer.normalize(d.nom());
                        return !nom.isEmpty() && (nom.equals(normHint)
                                || nom.contains(normHint)
                                || normHint.contains(nom)
                                || sharesSignificantToken(nom, normHint));
                    })
                    .toList();
            if (hintMatches.size() == 1) {
                return new DepartmentResult(hintMatches.get(0), null);
            }
            if (hintMatches.size() > 1) {
                return new DepartmentResult(null,
                        "Plusieurs départements correspondent à « " + hint + " ». Précisez lequel vous recherchez.");
            }
            return new DepartmentResult(null,
                    "Je ne trouve pas le département « " + hint + " ».");
        }
        if (containsPhrase(normalizedMessage, "departement")
                || containsPhrase(normalizedMessage, "dept")
                || containsPhrase(normalizedMessage, "department")) {
            return new DepartmentResult(null,
                    "Précisez le département recherché (par exemple : Électrique ou Informatique).");
        }
        return new DepartmentResult(null, null);
    }

    private static boolean sharesSignificantToken(String first, String second) {
        Set<String> firstTokens = tokens(first);
        for (String token : tokens(second)) {
            if (token.length() >= 4 && firstTokens.contains(token)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- résolution équipements

    private static boolean matchesEquipment(EquipementDto equipement, String hint) {
        String name = ChatTextNormalizer.normalize(equipement.nom());
        String code = ChatTextNormalizer.normalize(equipement.code());
        if (containsPhrase(name, hint) || containsPhrase(code, hint)) {
            return true;
        }
        // Alias français courant : « vidéoprojecteur / projecteur » correspond au Data Show du catalogue.
        if (hint.equals("projecteur")) {
            return containsPhrase(name, "data show") || containsPhrase(name, "projecteur");
        }
        return false;
    }

    // ---------------------------------------------------------------- outils texte

    private static boolean containsPhrase(String haystack, String needle) {
        if (haystack == null || needle == null || needle.isBlank()) {
            return false;
        }
        String pattern = "(?<![a-z0-9])" + Pattern.quote(needle) + "(?![a-z0-9])";
        return Pattern.compile(pattern).matcher(haystack).find();
    }

    private static Set<String> tokens(String value) {
        Set<String> result = new LinkedHashSet<>();
        if (value == null) {
            return result;
        }
        for (String token : value.split("[^a-z0-9]+")) {
            if (!token.isEmpty()) {
                result.add(token);
            }
        }
        return result;
    }
}
