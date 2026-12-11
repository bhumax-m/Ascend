# Ascend

**Level up your real life.** Ascend is an Android productivity app that turns your day into an RPG, inspired by "System" stories like Solo Leveling. Tasks become quests and dungeons, habits grow plants in a garden that a shadow army protects, and every real-life win makes your hunter stronger.

## Features

- **Today page**: everything you need right now in one list: classes, quests, habits and a focus button.
- **Quests and dungeons**: daily quests with a midnight penalty, ranked dungeons (E–S) for bigger tasks, natural-language quick add ("gym tomorrow 6pm alarm").
- **Habits and the Sanctuary**: each habit plants something that grows from seed to bloom with check-ins. Miss twice and monsters raid at night unless a shadow stands guard.
- **Shadow army**: extract shadows from hard dungeons, habits and weekly bosses. Name them, rank them up (Knight, Guardian, Assassin, Mage, Scout), and send them into automatic or hand-played battles.
- **Focus timers** with an app lock that blocks distracting apps while you work.
- **Plan**: timetable, calendar, exams and study planning. Import a course handout (PDF/Word) to pull out exam dates, weights and topics, or paste a class list to fill the timetable.
- **Stats and growth**: levels, EXP, gold, stats, rank, and a "1% better every day" growth chart.
- **Themes** unlocked by your soldiers, with your commander shown behind the app.
- **Shop and the devil's loan**: spend gold on your own rewards, or borrow from a charming devil who always collects.
- **Home-screen widgets**, a guided interactive tour, and a developer panel for testing.

## Built with

Kotlin, Jetpack Compose, Robolectric screenshot and unit tests. Built with Claude Code. Character art was made with image-generation AIs and cut out with the scripts in `tools/`.

## Building

Open the project in Android Studio and run the `app` configuration on a phone or emulator (Android 9+).

Three sound clips are not included in this repository. Before building, add your own short audio files to `app/src/main/res/raw/` with these names:
`sfx_user_level_up.mp3`, `sfx_user_menu_pop.mp3`, `sfx_user_system_popup.mp3`.

Run the tests with:

```
./gradlew testDebugUnitTest
```
