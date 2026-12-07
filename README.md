# Inteligentny asystent hodowcy bydła

Aplikacja mobilna dla hodowców bydła, która przejmuje papierkową robotę: prowadzi
ewidencję stada, pilnuje terminów zgłoszeń do IRZplus, odczytuje kolczyki aparatem
i przez NFC, rozmawia z hodowcą jak asystent i wystawia zwierzęta na sprzedaż
w portalu jarmark.pl.

Aplikacja działa offline — w oborze, na pastwisku, bez zasięgu — i synchronizuje się
z serwerem, gdy tylko pojawi się połączenie.

---

## Funkcje

### Ewidencja stada
- Karta każdego zwierzęcia: kolczyk, imię, rasa, płeć, data urodzenia, matka, historia
  zdarzeń i leczeń.
- Wyszukiwanie po kolczyku, imieniu i rasie, sortowanie i filtry.
- Statystyki stada: liczebność, struktura płci i wieku, grupy użytkowe, rasy.

### Odczyt kolczyków
- **Skanuj, żeby znaleźć** — zeskanowanie kolczyka na liście stada od razu otwiera kartę
  sztuki. Gdy kolczyka nie ma w ewidencji, aplikacja proponuje dodanie sztuki z wpisanym
  numerem.
- **Obchód (skanowanie seryjne)** — kolejne kolczyki trafiają na listę, a potem jedną
  akcją zapisuje się **leczenie grupowe** (np. szczepienie) albo **ubycie grupowe**
  (np. kilka byków do jednego skupu). Sztuki spoza stada są automatycznie pomijane.
- **Skaner aparatem** — kody kreskowe i QR z kolczyków urzędowych, z kontrolą cyfry
  kontrolnej numeru `PL` + 12 cyfr. Latarka do pracy w słabym świetle.
- **NFC / RFID** — odczyt elektronicznych kolczyków zgodnych z ISO 11784/11785.
- Każdy odczyt potwierdza **dźwięk i wibracja** — nie trzeba patrzeć w ekran.

### Zgłoszenia IRZplus
- Urodzenie, przybycie, ubycie i padnięcie rejestrowane jednym formularzem
  i wysyłane do IRZplus prosto z karty zwierzęcia.
- **Terminy zgłoszeń** — widok zdarzeń, które czekają na zgłoszenie, z odliczaniem
  ustawowych 7 dni i wyróżnieniem tych, którym termin się kończy.
- Zgłoszenia wykonane bez zasięgu trafiają do kolejki i wysyłają się same.
- Odrzucone zgłoszenie pokazuje powód odmowy rejestru i można je poprawić.

### Leczenia i karencje
- Rejestr zabiegów weterynaryjnych z lekiem i okresem karencji.
- Aktywne karencje widoczne na karcie zwierzęcia.
- **Ostrzeżenie o karencji przy sprzedaży** — ubycie sztuki w karencji wymaga
  potwierdzenia, że nie trafi do uboju, a karta ogłoszenia przypomina o poinformowaniu
  kupującego.

### Przypomnienia
- Codziennie o 7:00 powiadomienie o zgłoszeniach do IRZplus, którym kończy się termin
  albo które rejestr odrzucił, oraz o ostatnim dniu karencji po leczeniu.
- Dotknięcie powiadomienia otwiera właściwy ekran — terminy zgłoszeń albo kartę sztuki.
- Przypomnienia działają na danych z telefonu, także bez zasięgu.

### Asystent
Hodowca pisze zwyczajnie, np. *„które krowy mają jeszcze karencję?”* albo *„zapisz
leczenie krowy PL005412381037, antybiotyk, karencja 7 dni”*, a asystent odpowiada na podstawie danych
stada i może je uzupełnić.

- Odpowiada na pytania o stado, terminy zgłoszeń i karencje.
- Dopisuje zwierzęta, zdarzenia i leczenia — ale **każdy zapis wymaga zatwierdzenia**
  przez hodowcę. Bez kliknięcia „Zatwierdź” nic się nie zmienia.
- Wszystkie działania asystenta, także odrzucone, trafiają do dziennika.

### Sprzedaż w jarmark.pl
- Ogłoszenie zakłada się z karty zwierzęcia — tytuł, opis, rasa, wiek i kolczyk
  wypełniają się same, hodowca podaje cenę.
- Przed wystawieniem dane sztuki są porównywane z rejestrem IRZplus. Ogłoszenie
  dostaje odznakę **„Dane potwierdzone w IRZplus”**, a sztuki rozliczonej w rejestrze
  (sprzedanej, padłej) nie da się wystawić.
- Publikacja w portalu [jarmark.pl](https://jarmark.pl/handel) w trzech krokach:
  potwierdzenie w IRZplus → połączenie konta jarmark.pl → komplet danych.
- Wycofanie i sprzedaż automatycznie zdejmują ogłoszenie z portalu. Po sprzedaży
  aplikacja przypomina o zgłoszeniu ubycia.

### Wygoda pracy
- Pełne działanie bez internetu, synchronizacja w tle.
- Dane widoczne na kilku urządzeniach — zmiany z serwera i od asystenta trafiają na
  telefon automatycznie.
- Kolory z tapety systemu (Material You) i tryb wysokiego kontrastu do pracy w pełnym
  słońcu.

---

## Architektura

```
┌─────────────────────────┐        ┌──────────────────────────┐
│  Aplikacja Android      │  HTTP  │  Serwer (FastAPI)        │
│  Room · kolejka offline ├───────►│  ewidencja · sync        │──► IRZplus
│  skaner · NFC           │        │  asystent (LLM)          │──► model językowy
└───────────┬─────────────┘        └──────────────────────────┘
            │ OAuth 2.0 + PKCE
            ▼
      jarmark.pl
```

- **Offline-first.** Telefon zapisuje każdą zmianę w lokalnej bazie i kolejce
  synchronizacji. Wysyłka ruszy sama po odzyskaniu połączenia, a pobieranie zmian
  z serwera nie nadpisuje niczego, co czeka na wysłanie.
- **Asystent po stronie serwera.** Klucz do modelu językowego nigdy nie trafia na
  telefon. Zasadę „zapis tylko po zatwierdzeniu” wymusza serwer, a nie treść promptu.
- **Bezpieczne logowanie do jarmark.pl.** Hodowca loguje się w przeglądarce systemowej
  (OAuth 2.0 + PKCE), aplikacja nigdy nie widzi hasła. Tokeny są szyfrowane kluczem
  z Android Keystore.
- **Publikacja odporna na zerwane połączenie.** Każdy krok wystawiania jest utrwalany,
  a publikacja idzie z kluczem idempotencji — ponowienie niczego nie zdubluje.

## Technologie

| Warstwa | Technologie |
|---|---|
| Aplikacja mobilna | Kotlin, Jetpack Compose, Material 3, Hilt, Room, WorkManager, Retrofit, kotlinx.serialization, CameraX, ML Kit, Android NFC |
| Serwer | Python 3.12, FastAPI, SQLAlchemy, Pydantic, SQLite |
| Asystent | Anthropic Claude (wywołania narzędzi z polityką potwierdzania zapisów) |
| Integracje | IRZplus (ARiMR), jarmark.pl (OAuth 2.0 + PKCE) |

Wymagania urządzenia: Android 9 (API 28) lub nowszy.

---

## Uruchomienie

### Serwer

```powershell
cd HerdManagementBackend
python -m venv .venv
.venv\Scripts\Activate.ps1
pip install -r requirements.txt
copy .env.example .env          # uzupełnij LLM_API_KEY
uvicorn main:app --host 0.0.0.0 --port 8000 --reload
```

Dokumentacja API (Swagger UI): `http://localhost:8000/docs`.
Bez klucza `LLM_API_KEY` serwer działa normalnie, wyłączony jest tylko asystent.

### Aplikacja

1. Otwórz `HerdManagementMobile/` w Android Studio i zsynchronizuj Gradle.
2. Uruchom na telefonie lub emulatorze (API 28+).

Adres serwera jest wykrywany automatycznie podczas budowania (adres IP komputera
w sieci lokalnej), więc telefon w tej samej sieci Wi-Fi połączy się bez konfiguracji.
Opcjonalne ustawienia w `HerdManagementMobile/local.properties`:

```properties
herd.baseUrl=http://192.168.1.10:8000/   # stały adres serwera zamiast wykrywania
jarmark.clientId=...                     # identyfikator aplikacji w jarmark.pl
```

Bez `jarmark.clientId` aplikacja działa w pełni, ukryta jest tylko publikacja
w jarmark.pl. Identyfikator uzyskuje się jednorazową rejestracją aplikacji
(Dynamic Client Registration) na `https://my.soft.house`.

### Testy

```powershell
# serwer
cd HerdManagementBackend
python -m pytest

# aplikacja
cd HerdManagementMobile
.\gradlew testDebugUnitTest
```

---

## IRZplus — tryb demonstracyjny

Produkcyjne API IRZplus jest dostępne wyłącznie dla zarejestrowanych producentów
i nie ma środowiska testowego. Serwer zawiera więc symulator IRZplus, który odwzorowuje
zachowanie rejestru: nadaje numery dokumentów, odrzuca błędne zgłoszenia z podaniem
przyczyny i prowadzi rejestr zwierząt producenta. Aplikacja komunikuje się z nim tak
samo, jak z prawdziwym systemem, więc przejście na produkcyjne API dotyczy wyłącznie
serwera.

Rejestr symulatora jest przechowywany w pamięci i czyści się przy restarcie serwera.

---

## Autor

**Bartosz Sulecki** — projekt i implementacja.
