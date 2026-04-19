# AsystentAI

Aplikacja mobilna na system Android wspierająca osoby z dysfunkcją wzroku. Wykorzystuje model multimodalny GPT-4o-mini do analizy obrazu z kamery i przekazywania użytkownikowi informacji głosowej o otoczeniu.

## Wymagania

- Android Studio Hedgehog (2023.1.1) lub nowszy
- JDK 11 (dołączony do Android Studio)
- Android SDK z API level 34
- Urządzenie fizyczne z systemem Android 7.0 (API level 24) lub nowszym
- Aktywny klucz API OpenAI

## Konfiguracja klucza API

> ⚠️ Klucz API nie jest dołączony do repozytorium ze względów bezpieczeństwa.  
> Przed uruchomieniem aplikacji należy dodać go ręcznie.

1. Utwórz konto na [platform.openai.com](https://platform.openai.com) i wygeneruj klucz API.

2. Otwórz plik `local.properties` w głównym folderze projektu (jeśli plik nie istnieje, utwórz go).

3. Dodaj następującą linię, zastępując `TWOJ_KLUCZ` wygenerowanym kluczem:

```
OPENAI_API_KEY=TWOJ_KLUCZ
```

Przykład gotowego pliku `local.properties`:
```
sdk.dir=C\:\\Users\\nazwauzytkownika\\AppData\\Local\\Android\\Sdk
OPENAI_API_KEY=sk-proj-xxxxxxxxxxxxxxxxxxxx
```

> ℹ️ Linia `sdk.dir` jest generowana automatycznie przez Android Studio przy pierwszym otwarciu projektu — nie trzeba jej dodawać ręcznie.

4. Zsynchronizuj projekt z Gradle: **File → Sync Project with Gradle Files**

## Uruchomienie

1. Podłącz urządzenie Android kablem USB i włącz **Debugowanie USB** w Opcjach deweloperskich.
2. Wybierz urządzenie z listy dostępnych urządzeń w Android Studio.
3. Kliknij **Run** lub użyj skrótu `Shift + F10`.
4. Przy pierwszym uruchomieniu zaakceptuj prośby o dostęp do kamery i mikrofonu.

## Struktura projektu

```
app/src/main/java/inz/asystentai/
├── MainActivityAsystent.kt       # Główna aktywność
├── ui/
│   ├── ResponseScreen2.kt        # Interfejs użytkownika (Jetpack Compose)
│   ├── MainViewModel.kt          # Logika i stan aplikacji
│   ├── MainViewModelFactory.kt
│   └── state/
│       ├── MainUiState.kt        # Model stanu UI
│       └── FeedbackCommand.kt    # Klasyfikacja bezpieczeństwa
├── domain/
│   ├── voice/
│   │   ├── VoiceCommand.kt       # Komendy głosowe
│   │   ├── VoiceCommandHandler.kt
│   │   └── VoiceEffect.kt
│   └── scheduler/
│       └── FrequencyScheduler.kt # Auto-analiza cykliczna
├── data/
│   └── openai/
│       └── OpenAiAssistantService.kt  # Komunikacja z API OpenAI
├── platform/
│   ├── camera/
│   │   ├── CameraController.kt
│   │   └── ImageEncoding.kt
│   ├── audio/
│   │   ├── SoundPlayer.kt
│   │   └── NoiseDetector.kt
│   └── tts/
│       └── TtsController.kt
└── core/
    └── logging/
        └── AppLogger.kt
```

## Komendy głosowe

| Komenda | Działanie |
|---|---|
| `asystent wyślij` | Wysyła zapytanie o analizę obrazu |
| `tryb zwięzły` | Przełącza na tryb zwięzły |
| `tryb opisowy` | Przełącza na tryb opisowy |
| `tryb szczegółowy` | Przełącza na tryb szczegółowy |
| `szukaj <obiekt>` | Wyszukuje wskazany obiekt na obrazie |
| `włącz powiadomienia` | Włącza tryb sygnałów dźwiękowych |
| `włącz odczyt` | Włącza tryb odczytu TTS |
| `ustaw częstotliwość na <N>` | Ustawia auto-analizę co N sekund |
| `wyłącz częstotliwość` | Wyłącza auto-analizę |
| `sprawdź tryb` | Odczytuje aktualny tryb pracy |
| `wymień opcje` | Odczytuje dostępne komendy |
