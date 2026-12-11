package com.example.producitivityapp.data

import kotlin.random.Random

data class Quote(val text: String, val author: String)

/** Short, widely-quoted lines shown as the System's morning message. */
object Quotes {
    val all = listOf(
        Quote("The journey of a thousand miles begins with one step.", "Lao Tzu"),
        Quote("It does not matter how slowly you go as long as you do not stop.", "Confucius"),
        Quote("The man who moves a mountain begins by carrying away small stones.", "Confucius"),
        Quote("Waste no more time arguing about what a good man should be. Be one.", "Marcus Aurelius"),
        Quote("Difficulties strengthen the mind, as labor does the body.", "Seneca"),
        Quote("Luck is what happens when preparation meets opportunity.", "Seneca"),
        Quote("No man is free who is not master of himself.", "Epictetus"),
        Quote("First say to yourself what you would be; and then do what you have to do.", "Epictetus"),
        Quote("We are what we repeatedly do. Excellence, then, is not an act, but a habit.", "Will Durant"),
        Quote("Well done is better than well said.", "Benjamin Franklin"),
        Quote("Energy and persistence conquer all things.", "Benjamin Franklin"),
        Quote("Our greatest weakness lies in giving up. The most certain way to succeed is always to try just one more time.", "Thomas Edison"),
        Quote("Genius is one percent inspiration and ninety-nine percent perspiration.", "Thomas Edison"),
        Quote("Do what you can, with what you have, where you are.", "Theodore Roosevelt"),
        Quote("Start where you are. Use what you have. Do what you can.", "Arthur Ashe"),
        Quote("Knowing is not enough; we must apply. Willing is not enough; we must do.", "Johann Wolfgang von Goethe"),
        Quote("He who has a why to live can bear almost any how.", "Friedrich Nietzsche"),
        Quote("Great things are done by a series of small things brought together.", "Vincent van Gogh"),
        Quote("Patience and perseverance have a magical effect before which difficulties disappear.", "John Quincy Adams"),
        Quote("Discipline is the bridge between goals and accomplishment.", "Jim Rohn"),
        Quote("Success is the sum of small efforts, repeated day in and day out.", "Robert Collier"),
        Quote("Motivation is what gets you started. Habit is what keeps you going.", "Jim Ryun"),
        Quote("You miss 100% of the shots you don't take.", "Wayne Gretzky"),
        Quote("Hard work beats talent when talent doesn't work hard.", "Tim Notke"),
        Quote("Strength does not come from winning. Your struggles develop your strengths.", "Arnold Schwarzenegger"),
        Quote("Don't watch the clock; do what it does. Keep going.", "Sam Levenson"),
        Quote("The only way to do great work is to love what you do.", "Steve Jobs"),
        Quote("It always seems impossible until it's done.", "Nelson Mandela"),
        Quote("Fall seven times, stand up eight.", "Japanese proverb"),
        Quote("Little by little, one travels far.", "Spanish proverb"),
        Quote("The best time to plant a tree was twenty years ago. The second best time is now.", "Proverb"),
        Quote("A smooth sea never made a skilled sailor.", "English proverb"),
        // The System's own words
        Quote("Every gate you clear makes the next one smaller.", "The System"),
        Quote("Rest is part of training. Quitting is not.", "The System"),
        Quote("No one levels up by watching others raid.", "The System"),
        Quote("Your weakest day still counts if you show up.", "The System"),
        Quote("The rank you want is earned one dungeon at a time.", "The System"),
        Quote("Today's E-rank task is tomorrow's S-rank strength.", "The System"),
        Quote("Strength is a habit, not a gift.", "The System"),
        Quote("You don't need to feel ready. You need to begin.", "The System"),
    )

    fun random(): Quote = all.random()
}

enum class Category(val label: String) {
    WORKOUT("Workout"),
    STUDY("Study"),
    FAMILY("Family"),
    HEALTH("Health"),
    MIND("Mind"),
    LIFE("Life"),
    SOCIAL("Social"),
    CREATIVE("Creative"),
}

data class Suggestion(val title: String, val category: Category, val stat: Stat, val difficulty: Difficulty)

/** Ideas the System offers on the dungeon board. */
object Suggestions {
    private fun s(t: String, c: Category, st: Stat, d: Difficulty) = Suggestion(t, c, st, d)

    val all = listOf(
        // Workout
        s("50 push-ups (any sets)", Category.WORKOUT, Stat.STR, Difficulty.C),
        s("100 bodyweight squats", Category.WORKOUT, Stat.STR, Difficulty.C),
        s("Plank for 3 minutes total", Category.WORKOUT, Stat.VIT, Difficulty.D),
        s("Run or jog 3 km", Category.WORKOUT, Stat.AGI, Difficulty.B),
        s("20-minute HIIT session", Category.WORKOUT, Stat.AGI, Difficulty.B),
        s("Full gym session", Category.WORKOUT, Stat.STR, Difficulty.A),
        s("15 minutes of stretching", Category.WORKOUT, Stat.AGI, Difficulty.E),
        s("Take the stairs all day", Category.WORKOUT, Stat.VIT, Difficulty.D),
        s("Cycle for 30 minutes", Category.WORKOUT, Stat.VIT, Difficulty.C),
        s("Skip rope for 10 minutes", Category.WORKOUT, Stat.AGI, Difficulty.C),
        // Study
        s("Deep work: 2 hours, phone away", Category.STUDY, Stat.INT, Difficulty.A),
        s("Finish one chapter of your textbook", Category.STUDY, Stat.INT, Difficulty.C),
        s("Solve 10 practice problems", Category.STUDY, Stat.INT, Difficulty.C),
        s("Review yesterday's notes", Category.STUDY, Stat.INT, Difficulty.D),
        s("Make flashcards for one topic", Category.STUDY, Stat.INT, Difficulty.D),
        s("Watch one lecture and summarise it", Category.STUDY, Stat.INT, Difficulty.C),
        s("Learn 15 new words in a language", Category.STUDY, Stat.INT, Difficulty.D),
        s("Start the assignment you're avoiding", Category.STUDY, Stat.SEN, Difficulty.B),
        s("Teach a concept to someone else", Category.STUDY, Stat.INT, Difficulty.B),
        s("Read a research article or long essay", Category.STUDY, Stat.INT, Difficulty.C),
        // Family
        s("Have a meal with family, no phones", Category.FAMILY, Stat.SEN, Difficulty.C),
        s("Call a parent or grandparent", Category.FAMILY, Stat.SEN, Difficulty.D),
        s("Help with dinner or the dishes", Category.FAMILY, Stat.VIT, Difficulty.D),
        s("Play a game with a sibling", Category.FAMILY, Stat.SEN, Difficulty.D),
        s("Go for a walk with family", Category.FAMILY, Stat.VIT, Difficulty.C),
        s("Ask a family member about their day and listen", Category.FAMILY, Stat.SEN, Difficulty.E),
        s("Plan a weekend outing together", Category.FAMILY, Stat.SEN, Difficulty.C),
        s("Look through old photos together", Category.FAMILY, Stat.SEN, Difficulty.D),
        // Health
        s("Drink 8 glasses of water", Category.HEALTH, Stat.VIT, Difficulty.D),
        s("In bed by 11 pm", Category.HEALTH, Stat.VIT, Difficulty.C),
        s("Eat a vegetable with every meal", Category.HEALTH, Stat.VIT, Difficulty.C),
        s("No sugary drinks today", Category.HEALTH, Stat.VIT, Difficulty.C),
        s("Cook a healthy meal yourself", Category.HEALTH, Stat.VIT, Difficulty.B),
        s("Get 15 minutes of sunlight", Category.HEALTH, Stat.VIT, Difficulty.E),
        // Mind
        s("Meditate for 10 minutes", Category.MIND, Stat.SEN, Difficulty.D),
        s("Journal: 3 things you're grateful for", Category.MIND, Stat.SEN, Difficulty.E),
        s("One hour with no social media", Category.MIND, Stat.SEN, Difficulty.C),
        s("Digital detox: no screens after 9 pm", Category.MIND, Stat.SEN, Difficulty.B),
        s("Write tomorrow's plan tonight", Category.MIND, Stat.INT, Difficulty.E),
        s("Read 20 pages of a book", Category.MIND, Stat.INT, Difficulty.D),
        // Life
        s("Clean and organise your desk", Category.LIFE, Stat.AGI, Difficulty.D),
        s("Do your laundry start to finish", Category.LIFE, Stat.VIT, Difficulty.C),
        s("Clear your inbox to zero", Category.LIFE, Stat.AGI, Difficulty.C),
        s("Make your bed as soon as you wake", Category.LIFE, Stat.AGI, Difficulty.E),
        s("Track every expense today", Category.LIFE, Stat.INT, Difficulty.D),
        s("Deep-clean one room", Category.LIFE, Stat.STR, Difficulty.B),
        // Social
        s("Message a friend you haven't talked to in a while", Category.SOCIAL, Stat.SEN, Difficulty.D),
        s("Compliment someone sincerely", Category.SOCIAL, Stat.SEN, Difficulty.E),
        s("Help a classmate or colleague", Category.SOCIAL, Stat.SEN, Difficulty.C),
        s("Meet a friend in person", Category.SOCIAL, Stat.SEN, Difficulty.C),
        // Creative
        s("Draw or sketch for 20 minutes", Category.CREATIVE, Stat.SEN, Difficulty.D),
        s("Practise an instrument for 30 minutes", Category.CREATIVE, Stat.AGI, Difficulty.C),
        s("Write 500 words of anything", Category.CREATIVE, Stat.INT, Difficulty.C),
        s("Build or fix something with your hands", Category.CREATIVE, Stat.STR, Difficulty.B),
    )

    /** A stable pick of [count] suggestions for a given day and reroll count, skipping [exclude]d titles. */
    fun pick(day: Long, reroll: Int, count: Int, exclude: Set<String>): List<Suggestion> {
        val r = Random(day * 31 + reroll)
        val pool = all.filter { it.title !in exclude }.shuffled(r)
        // Prefer variety: one per category first.
        val byCat = pool.distinctBy { it.category }
        return (byCat + pool).distinct().take(count)
    }
}
