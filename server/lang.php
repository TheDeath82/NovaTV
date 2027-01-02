<?php
declare(strict_types=1);

/**
 * Languages of the NovaTV server.
 *
 * App requests: the language comes from the Accept-Language header the app sends
 * (the app uses the language selected in its settings). Supported: de, en, es, tr,
 * fr, it, pt, pl, ru, nl, el. Without a header German is kept (old default).
 *
 * Admin panel: German and English, stored in the session (default German).
 */

const SUPPORTED_LANGS = ['de', 'en', 'es', 'tr', 'fr', 'it', 'pt', 'pl', 'ru', 'nl', 'el'];

/**
 * Language of an app request: first supported language of the Accept-Language header
 * (highest quality first, header order on ties). Without header: "de".
 * Unknown languages with a header: "en".
 */
function client_lang(): string
{
    $raw = trim((string)($_SERVER['HTTP_ACCEPT_LANGUAGE'] ?? ''));
    if ($raw === '') return 'de';
    $best = null;
    $bestQ = -1.0;
    $bestPos = PHP_INT_MAX;
    $pos = 0;
    foreach (explode(',', $raw) as $part) {
        $bits = explode(';', $part);
        $tag = strtolower(trim((string)$bits[0]));
        $q = 1.0;
        foreach (array_slice($bits, 1) as $p) {
            $p = trim((string)$p);
            if (stripos($p, 'q=') === 0) {
                $qv = trim(substr($p, 2));
                if (is_numeric($qv)) $q = (float)$qv;
            }
        }
        $idx = $pos++;
        if ($tag === '' || $tag === '*' || $q <= 0.0) continue;
        $primary = strtolower((string)preg_split('/[-_]/', $tag)[0]);
        if (!in_array($primary, SUPPORTED_LANGS, true)) continue;
        if ($q > $bestQ + 0.000001 || (abs($q - $bestQ) <= 0.000001 && $idx < $bestPos)) {
            $best = $primary;
            $bestQ = $q;
            $bestPos = $idx;
        }
    }
    return $best === null ? 'en' : $best;
}

/**
 * Translations of the app-facing server messages, keyed by the English text.
 * German and English come from the two arguments of T(); this table holds the
 * other nine languages. "%s" is replaced by Tf().
 */
const APP_I18N = [
    'Too many failed attempts. Please try again later.' => [
        'es' => 'Demasiados intentos fallidos. Inténtalo de nuevo más tarde.',
        'fr' => 'Trop de tentatives échouées. Veuillez réessayer plus tard.',
        'it' => 'Troppi tentativi non riusciti. Riprova più tardi.',
        'pt' => 'Muitas tentativas falhadas. Tente novamente mais tarde.',
        'nl' => 'Te veel mislukte pogingen. Probeer het later opnieuw.',
        'pl' => 'Zbyt wiele nieudanych prób. Spróbuj ponownie później.',
        'ru' => 'Слишком много неудачных попыток. Повторите попытку позже.',
        'el' => 'Πάρα πολλές αποτυχημένες προσπάθειες. Δοκιμάστε ξανά αργότερα.',
        'tr' => 'Çok fazla başarısız deneme. Lütfen daha sonra tekrar deneyin.',
    ],
    'Invalid MAC address.' => [
        'es' => 'Dirección MAC no válida.',
        'fr' => 'Adresse MAC non valide.',
        'it' => 'Indirizzo MAC non valido.',
        'pt' => 'Endereço MAC inválido.',
        'nl' => 'Ongeldig MAC-adres.',
        'pl' => 'Nieprawidłowy adres MAC.',
        'ru' => 'Неверный MAC-адрес.',
        'el' => 'Μη έγκυρη διεύθυνση MAC.',
        'tr' => 'Geçersiz MAC adresi.',
    ],
    'The device password does not match this server.' => [
        'es' => 'La contraseña del dispositivo no coincide con este servidor.',
        'fr' => "Le mot de passe de l'appareil ne correspond pas à ce serveur.",
        'it' => 'La password del dispositivo non corrisponde a questo server.',
        'pt' => 'A senha do dispositivo não corresponde a este servidor.',
        'nl' => 'Het apparaatwachtwoord komt niet overeen met deze server.',
        'pl' => 'Hasło urządzenia nie pasuje do tego serwera.',
        'ru' => 'Пароль устройства не соответствует этому серверу.',
        'el' => 'Ο κωδικός πρόσβασης της συσκευής δεν ταιριάζει με αυτόν τον διακομιστή.',
        'tr' => 'Cihaz parolası bu sunucuyla eşleşmiyor.',
    ],
    'Server error: %s' => [
        'es' => 'Error del servidor: %s',
        'fr' => 'Erreur du serveur : %s',
        'it' => 'Errore del server: %s',
        'pt' => 'Erro do servidor: %s',
        'nl' => 'Serverfout: %s',
        'pl' => 'Błąd serwera: %s',
        'ru' => 'Ошибка сервера: %s',
        'el' => 'Σφάλμα διακομιστή: %s',
        'tr' => 'Sunucu hatası: %s',
    ],
    'No session.' => [
        'es' => 'No hay sesión.',
        'fr' => 'Aucune session.',
        'it' => 'Nessuna sessione.',
        'pt' => 'Nenhuma sessão.',
        'nl' => 'Geen sessie.',
        'pl' => 'Brak sesji.',
        'ru' => 'Нет сессии.',
        'el' => 'Δεν υπάρχει συνεδρία.',
        'tr' => 'Oturum yok.',
    ],
    'The session is invalid. Please approve the device again.' => [
        'es' => 'La sesión no es válida. Vuelve a aprobar el dispositivo.',
        'fr' => "La session n'est pas valide. Veuillez approuver l'appareil à nouveau.",
        'it' => 'La sessione non è valida. Approva di nuovo il dispositivo.',
        'pt' => 'A sessão é inválida. Aprove o dispositivo novamente.',
        'nl' => 'De sessie is ongeldig. Keur het apparaat opnieuw goed.',
        'pl' => 'Sesja jest nieprawidłowa. Zatwierdź urządzenie ponownie.',
        'ru' => 'Сессия недействительна. Подтвердите устройство снова.',
        'el' => 'Η συνεδρία δεν είναι έγκυρη. Εγκρίνετε ξανά τη συσκευή.',
        'tr' => 'Oturum geçersiz. Lütfen cihazı yeniden onaylayın.',
    ],
    'Unknown action.' => [
        'es' => 'Acción desconocida.',
        'fr' => 'Action inconnue.',
        'it' => 'Azione sconosciuta.',
        'pt' => 'Ação desconhecida.',
        'nl' => 'Onbekende actie.',
        'pl' => 'Nieznana akcja.',
        'ru' => 'Неизвестное действие.',
        'el' => 'Άγνωστη ενέργεια.',
        'tr' => 'Bilinmeyen işlem.',
    ],
    'Unknown action. Only action=window is allowed.' => [
        'es' => 'Acción desconocida. Solo se permite action=window.',
        'fr' => 'Action inconnue. Seul action=window est autorisé.',
        'it' => 'Azione sconosciuta. È consentito solo action=window.',
        'pt' => 'Ação desconhecida. Apenas action=window é permitido.',
        'nl' => 'Onbekende actie. Alleen action=window is toegestaan.',
        'pl' => 'Nieznana akcja. Dozwolone jest tylko action=window.',
        'ru' => 'Неизвестное действие. Разрешено только action=window.',
        'el' => 'Άγνωστη ενέργεια. Επιτρέπεται μόνο action=window.',
        'tr' => 'Bilinmeyen işlem. Yalnızca action=window kullanılabilir.',
    ],
    'from and to must be Unix timestamps.' => [
        'es' => 'from y to deben ser marcas de tiempo Unix.',
        'fr' => 'from et to doivent être des horodatages Unix.',
        'it' => 'from e to devono essere timestamp Unix.',
        'pt' => 'from e to devem ser carimbos de data Unix.',
        'nl' => 'from en to moeten Unix-tijdstempels zijn.',
        'pl' => 'from i to muszą być znacznikami czasu Unix.',
        'ru' => 'from и to должны быть метками времени Unix.',
        'el' => 'Τα from και to πρέπει να είναι χρονικές σφραγίδες Unix.',
        'tr' => 'from ve to Unix zaman damgaları olmalıdır.',
    ],
    'Invalid time window (to must be greater than from).' => [
        'es' => 'Ventana de tiempo no válida (to debe ser mayor que from).',
        'fr' => 'Fenêtre de temps non valide (to doit être supérieur à from).',
        'it' => 'Intervallo di tempo non valido (to deve essere maggiore di from).',
        'pt' => 'Janela de tempo inválida (to deve ser maior que from).',
        'nl' => 'Ongeldig tijdvenster (to moet groter zijn dan from).',
        'pl' => 'Nieprawidłowy przedział czasu (to musi być większe niż from).',
        'ru' => 'Неверный временной диапазон (to должно быть больше from).',
        'el' => 'Μη έγκυρο χρονικό διάστημα (το to πρέπει να είναι μεγαλύτερο από το from).',
        'tr' => "Geçersiz zaman aralığı (to, from'dan büyük olmalıdır).",
    ],
    'The time window can cover at most 8 days.' => [
        'es' => 'La ventana de tiempo puede abarcar como máximo 8 días.',
        'fr' => 'La fenêtre de temps peut couvrir au maximum 8 jours.',
        'it' => "L'intervallo di tempo può coprire al massimo 8 giorni.",
        'pt' => 'A janela de tempo pode cobrir no máximo 8 dias.',
        'nl' => 'Het tijdvenster mag maximaal 8 dagen omvatten.',
        'pl' => 'Przedział czasu może obejmować maksymalnie 8 dni.',
        'ru' => 'Временной диапазон может охватывать не более 8 дней.',
        'el' => 'Το χρονικό διάστημα μπορεί να καλύπτει έως 8 ημέρες.',
        'tr' => 'Zaman aralığı en fazla 8 günü kapsayabilir.',
    ],
    'Invalid channel ID.' => [
        'es' => 'ID de canal no válido.',
        'fr' => 'ID de chaîne non valide.',
        'it' => 'ID canale non valido.',
        'pt' => 'ID de canal inválido.',
        'nl' => 'Ongeldige kanaal-ID.',
        'pl' => 'Nieprawidłowy identyfikator kanału.',
        'ru' => 'Неверный идентификатор канала.',
        'el' => 'Μη έγκυρο αναγνωριστικό καναλιού.',
        'tr' => 'Geçersiz kanal kimliği.',
    ],
    'No channels given.' => [
        'es' => 'No se indicaron canales.',
        'fr' => 'Aucune chaîne indiquée.',
        'it' => 'Nessun canale specificato.',
        'pt' => 'Nenhum canal informado.',
        'nl' => 'Geen kanalen opgegeven.',
        'pl' => 'Nie podano kanałów.',
        'ru' => 'Каналы не указаны.',
        'el' => 'Δεν δόθηκαν κανάλια.',
        'tr' => 'Kanal belirtilmedi.',
    ],
    'Too many channels requested (max. 200).' => [
        'es' => 'Se solicitaron demasiados canales (máx. 200).',
        'fr' => 'Trop de chaînes demandées (max. 200).',
        'it' => 'Troppi canali richiesti (max 200).',
        'pt' => 'Muitos canais solicitados (máx. 200).',
        'nl' => 'Te veel kanalen opgevraagd (max. 200).',
        'pl' => 'Zażądano zbyt wielu kanałów (maks. 200).',
        'ru' => 'Запрошено слишком много каналов (макс. 200).',
        'el' => 'Ζητήθηκαν πάρα πολλά κανάλια (μέγ. 200).',
        'tr' => 'Çok fazla kanal istendi (en fazla 200).',
    ],
    'No IPTV credentials are stored for this device yet. Contact your administrator.' => [
        'es' => 'Todavía no hay credenciales de IPTV guardadas para este dispositivo. Contacta con tu administrador.',
        'fr' => "Aucun identifiant IPTV n'est encore enregistré pour cet appareil. Contactez votre administrateur.",
        'it' => 'Non sono ancora state salvate credenziali IPTV per questo dispositivo. Contatta il tuo amministratore.',
        'pt' => 'Ainda não há credenciais de IPTV salvas para este dispositivo. Fale com o seu administrador.',
        'nl' => 'Er zijn nog geen IPTV-inloggegevens voor dit apparaat opgeslagen. Neem contact op met je beheerder.',
        'pl' => 'Dla tego urządzenia nie zapisano jeszcze danych logowania IPTV. Skontaktuj się z administratorem.',
        'ru' => 'Для этого устройства ещё не сохранены данные доступа IPTV. Обратитесь к администратору.',
        'el' => 'Δεν έχουν αποθηκευτεί ακόμη διαπιστευτήρια IPTV για αυτήν τη συσκευή. Επικοινωνήστε με τον διαχειριστή σας.',
        'tr' => 'Bu cihaz için henüz IPTV giriş bilgileri kayıtlı değil. Yöneticinize başvurun.',
    ],
    'Untitled' => [
        'es' => 'Sin título',
        'fr' => 'Sans titre',
        'it' => 'Senza titolo',
        'pt' => 'Sem título',
        'nl' => 'Zonder titel',
        'pl' => 'Bez tytułu',
        'ru' => 'Без названия',
        'el' => 'Χωρίς τίτλο',
        'tr' => 'Başlıksız',
    ],
    'This device is blocked. Contact your administrator.' => [
        'es' => 'Este dispositivo está bloqueado. Contacta con tu administrador.',
        'fr' => 'Cet appareil est bloqué. Contactez votre administrateur.',
        'it' => 'Questo dispositivo è bloccato. Contatta il tuo amministratore.',
        'pt' => 'Este dispositivo está bloqueado. Fale com o seu administrador.',
        'nl' => 'Dit apparaat is geblokkeerd. Neem contact op met je beheerder.',
        'pl' => 'To urządzenie zostało zablokowane. Skontaktuj się z administratorem.',
        'ru' => 'Это устройство заблокировано. Обратитесь к администратору.',
        'el' => 'Αυτή η συσκευή είναι αποκλεισμένη. Επικοινωνήστε με τον διαχειριστή σας.',
        'tr' => 'Bu cihaz engellendi. Yöneticinize başvurun.',
    ],
    'This device is not approved.' => [
        'es' => 'Este dispositivo no está aprobado.',
        'fr' => "Cet appareil n'est pas approuvé.",
        'it' => 'Questo dispositivo non è approvato.',
        'pt' => 'Este dispositivo não está aprovado.',
        'nl' => 'Dit apparaat is niet goedgekeurd.',
        'pl' => 'To urządzenie nie jest zatwierdzone.',
        'ru' => 'Это устройство не подтверждено.',
        'el' => 'Αυτή η συσκευή δεν έχει εγκριθεί.',
        'tr' => 'Bu cihaz onaylanmadı.',
    ],
    'The approval for this device expired on %s.' => [
        'es' => 'La aprobación de este dispositivo caducó el %s.',
        'fr' => "L'approbation de cet appareil a expiré le %s.",
        'it' => "L'approvazione di questo dispositivo è scaduta il %s.",
        'pt' => 'A aprovação deste dispositivo expirou em %s.',
        'nl' => 'De goedkeuring voor dit apparaat is verlopen op %s.',
        'pl' => 'Zatwierdzenie tego urządzenia wygasło dnia %s.',
        'ru' => 'Подтверждение этого устройства истекло %s.',
        'el' => 'Η έγκριση αυτής της συσκευής έληξε στις %s.',
        'tr' => 'Bu cihazın onayı %s tarihinde sona erdi.',
    ],
    'The device is registered and waits for administrator approval.' => [
        'es' => 'El dispositivo está registrado y espera la aprobación del administrador.',
        'fr' => "L'appareil est enregistré et attend l'approbation de l'administrateur.",
        'it' => "Il dispositivo è registrato e attende l'approvazione dell'amministratore.",
        'pt' => 'O dispositivo está registrado e aguarda a aprovação do administrador.',
        'nl' => 'Het apparaat is geregistreerd en wacht op goedkeuring door de beheerder.',
        'pl' => 'Urządzenie jest zarejestrowane i czeka na zatwierdzenie przez administratora.',
        'ru' => 'Устройство зарегистрировано и ожидает подтверждения администратора.',
        'el' => 'Η συσκευή είναι καταχωρισμένη και αναμένει την έγκριση του διαχειριστή.',
        'tr' => 'Cihaz kaydedildi ve yönetici onayını bekliyor.',
    ],
    'The device is approved.' => [
        'es' => 'El dispositivo está aprobado.',
        'fr' => "L'appareil est approuvé.",
        'it' => 'Il dispositivo è approvato.',
        'pt' => 'O dispositivo está aprovado.',
        'nl' => 'Het apparaat is goedgekeurd.',
        'pl' => 'Urządzenie jest zatwierdzone.',
        'ru' => 'Устройство подтверждено.',
        'el' => 'Η συσκευή έχει εγκριθεί.',
        'tr' => 'Cihaz onaylandı.',
    ],
    'Access denied.' => [
        'es' => 'Acceso denegado.',
        'fr' => 'Accès refusé.',
        'it' => 'Accesso negato.',
        'pt' => 'Acesso negado.',
        'nl' => 'Toegang geweigerd.',
        'pl' => 'Odmowa dostępu.',
        'ru' => 'Доступ запрещён.',
        'el' => 'Απόρριψη πρόσβασης.',
        'tr' => 'Erişim reddedildi.',
    ],
    'Invalid request.' => [
        'es' => 'Solicitud no válida.',
        'fr' => 'Requête non valide.',
        'it' => 'Richiesta non valida.',
        'pt' => 'Solicitação inválida.',
        'nl' => 'Ongeldig verzoek.',
        'pl' => 'Nieprawidłowe żądanie.',
        'ru' => 'Неверный запрос.',
        'el' => 'Μη έγκυρο αίτημα.',
        'tr' => 'Geçersiz istek.',
    ],
    'Invalid start time (expected YYYY-MM-DD:HH-MM).' => [
        'es' => 'Hora de inicio no válida (se esperaba YYYY-MM-DD:HH-MM).',
        'fr' => 'Heure de début non valide (attendu YYYY-MM-DD:HH-MM).',
        'it' => 'Ora di inizio non valida (previsto YYYY-MM-DD:HH-MM).',
        'pt' => 'Hora de início inválida (esperado YYYY-MM-DD:HH-MM).',
        'nl' => 'Ongeldige starttijd (verwacht YYYY-MM-DD:HH-MM).',
        'pl' => 'Nieprawidłowy czas rozpoczęcia (oczekiwano YYYY-MM-DD:HH-MM).',
        'ru' => 'Неверное время начала (ожидается YYYY-MM-DD:HH-MM).',
        'el' => 'Μη έγκυρη ώρα έναρξης (αναμενόταν YYYY-MM-DD:HH-MM).',
        'tr' => 'Geçersiz başlangıç saati (YYYY-MM-DD:HH-MM bekleniyor).',
    ],
    'Invalid duration (1 to 600 minutes).' => [
        'es' => 'Duración no válida (de 1 a 600 minutos).',
        'fr' => 'Durée non valide (de 1 à 600 minutes).',
        'it' => 'Durata non valida (da 1 a 600 minuti).',
        'pt' => 'Duração inválida (de 1 a 600 minutos).',
        'nl' => 'Ongeldige duur (1 tot 600 minuten).',
        'pl' => 'Nieprawidłowy czas trwania (od 1 do 600 minut).',
        'ru' => 'Неверная длительность (от 1 до 600 минут).',
        'el' => 'Μη έγκυρη διάρκεια (1 έως 600 λεπτά).',
        'tr' => 'Geçersiz süre (1 ile 600 dakika).',
    ],
    'No IPTV credentials are stored for this device.' => [
        'es' => 'No hay credenciales de IPTV guardadas para este dispositivo.',
        'fr' => "Aucun identifiant IPTV n'est enregistré pour cet appareil.",
        'it' => 'Non ci sono credenziali IPTV salvate per questo dispositivo.',
        'pt' => 'Não há credenciais de IPTV salvas para este dispositivo.',
        'nl' => 'Er zijn geen IPTV-inloggegevens voor dit apparaat opgeslagen.',
        'pl' => 'Dla tego urządzenia nie zapisano danych logowania IPTV.',
        'ru' => 'Для этого устройства не сохранены данные доступа IPTV.',
        'el' => 'Δεν υπάρχουν αποθηκευμένα διαπιστευτήρια IPTV για αυτήν τη συσκευή.',
        'tr' => 'Bu cihaz için kayıtlı IPTV giriş bilgisi yok.',
    ],
    'No action given.' => [
        'es' => 'No se indicó ninguna acción.',
        'fr' => 'Aucune action indiquée.',
        'it' => 'Nessuna azione specificata.',
        'pt' => 'Nenhuma ação informada.',
        'nl' => 'Geen actie opgegeven.',
        'pl' => 'Nie podano akcji.',
        'ru' => 'Действие не указано.',
        'el' => 'Δεν δόθηκε ενέργεια.',
        'tr' => 'İşlem belirtilmedi.',
    ],
    'The IPTV server is not reachable (HTTP %s).' => [
        'es' => 'No se puede acceder al servidor IPTV (HTTP %s).',
        'fr' => 'Le serveur IPTV est injoignable (HTTP %s).',
        'it' => 'Il server IPTV non è raggiungibile (HTTP %s).',
        'pt' => 'O servidor IPTV não está acessível (HTTP %s).',
        'nl' => 'De IPTV-server is niet bereikbaar (HTTP %s).',
        'pl' => 'Serwer IPTV jest niedostępny (HTTP %s).',
        'ru' => 'Сервер IPTV недоступен (HTTP %s).',
        'el' => 'Ο διακομιστής IPTV δεν είναι προσβάσιμος (HTTP %s).',
        'tr' => 'IPTV sunucusuna ulaşılamıyor (HTTP %s).',
    ],
    'The IPTV server sent an empty response.' => [
        'es' => 'El servidor IPTV envió una respuesta vacía.',
        'fr' => 'Le serveur IPTV a renvoyé une réponse vide.',
        'it' => 'Il server IPTV ha inviato una risposta vuota.',
        'pt' => 'O servidor IPTV enviou uma resposta vazia.',
        'nl' => 'De IPTV-server heeft een lege reactie gestuurd.',
        'pl' => 'Serwer IPTV przesłał pustą odpowiedź.',
        'ru' => 'Сервер IPTV вернул пустой ответ.',
        'el' => 'Ο διακομιστής IPTV έστειλε κενή απάντηση.',
        'tr' => 'IPTV sunucusu boş yanıt gönderdi.',
    ],
    'The IPTV server did not send valid JSON.' => [
        'es' => 'El servidor IPTV no envió un JSON válido.',
        'fr' => "Le serveur IPTV n'a pas renvoyé de JSON valide.",
        'it' => 'Il server IPTV non ha inviato un JSON valido.',
        'pt' => 'O servidor IPTV não enviou um JSON válido.',
        'nl' => 'De IPTV-server heeft geen geldige JSON gestuurd.',
        'pl' => 'Serwer IPTV nie przesłał poprawnego JSON.',
        'ru' => 'Сервер IPTV не прислал корректный JSON.',
        'el' => 'Ο διακομιστής IPTV δεν έστειλε έγκυρο JSON.',
        'tr' => 'IPTV sunucusu geçerli JSON göndermedi.',
    ],
    'The IPTV server rejected the credentials or reported an error.' => [
        'es' => 'El servidor IPTV rechazó las credenciales o informó de un error.',
        'fr' => 'Le serveur IPTV a refusé les identifiants ou signalé une erreur.',
        'it' => 'Il server IPTV ha rifiutato le credenziali o segnalato un errore.',
        'pt' => 'O servidor IPTV rejeitou as credenciais ou relatou um erro.',
        'nl' => 'De IPTV-server heeft de inloggegevens afgewezen of een fout gemeld.',
        'pl' => 'Serwer IPTV odrzucił dane logowania lub zgłosił błąd.',
        'ru' => 'Сервер IPTV отклонил данные доступа или сообщил об ошибке.',
        'el' => 'Ο διακομιστής IPTV απέρριψε τα διαπιστευτήρια ή ανέφερε σφάλμα.',
        'tr' => 'IPTV sunucusu giriş bilgilerini reddetti veya bir hata bildirdi.',
    ],
];

/** App-facing message in the request language (German first argument, English second). */
function T(string $de, string $en): string
{
    $lang = client_lang();
    if ($lang === 'de') return $de;
    if ($lang === 'en') return $en;
    if (isset(APP_I18N[$en][$lang])) return APP_I18N[$en][$lang];
    return $en;
}

/**
 * App-facing message with "%s" placeholders, filled from left to right with $args.
 * Example: Tf('... am %s abgelaufen.', '... expired on %s.', $exp)
 */
function Tf(string $de, string $en, ...$args): string
{
    $s = T($de, $en);
    foreach ($args as $arg) {
        $pos = strpos($s, '%s');
        if ($pos === false) break;
        $s = substr_replace($s, (string)$arg, $pos, 2);
    }
    return $s;
}

/** Language of the admin panel (session value, default German). */
function admin_lang(): string
{
    if (session_status() === PHP_SESSION_ACTIVE && ($_SESSION['admin_lang'] ?? '') === 'en') return 'en';
    return 'de';
}

/** Admin-panel text: German for admin language "de", English for "en". */
function A(string $de, string $en): string
{
    return admin_lang() === 'en' ? $en : $de;
}
