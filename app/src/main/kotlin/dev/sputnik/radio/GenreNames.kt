package dev.sputnik.radio

import androidx.annotation.StringRes
import java.util.Locale

/** Short enough for a pill; the catalog's own names are not. */
@get:StringRes
internal val Genre.label: Int get() = when (this) {
    Genre.NEWS -> R.string.show_genre_news
    Genre.HISTORY -> R.string.show_genre_history
    Genre.SCIENCE -> R.string.show_genre_science
    Genre.TRUE_CRIME -> R.string.show_genre_true_crime
    Genre.COMEDY -> R.string.show_genre_comedy
    Genre.SOCIETY -> R.string.show_genre_society
    Genre.TECHNOLOGY -> R.string.show_genre_technology
    Genre.BUSINESS -> R.string.show_genre_business
    Genre.HEALTH -> R.string.show_genre_health
    Genre.EDUCATION -> R.string.show_genre_education
    Genre.SPORTS -> R.string.show_genre_sports
    Genre.KIDS -> R.string.show_genre_kids
    Genre.FICTION -> R.string.show_genre_fiction
    Genre.MUSIC -> R.string.show_genre_music
    Genre.FILM -> R.string.show_genre_film
    Genre.ARTS -> R.string.show_genre_arts
    Genre.LEISURE -> R.string.show_genre_leisure
    Genre.RELIGION -> R.string.show_genre_religion
    Genre.GOVERNMENT -> R.string.show_genre_government
    Genre.POLITICS -> R.string.show_genre_politics
    Genre.DAILY_NEWS -> R.string.show_genre_daily_news
    Genre.BUSINESS_NEWS -> R.string.show_genre_business_news
    Genre.TECH_NEWS -> R.string.show_genre_tech_news
    Genre.ASTRONOMY -> R.string.show_genre_astronomy
    Genre.PHYSICS -> R.string.show_genre_physics
    Genre.BIOLOGY -> R.string.show_genre_biology
    Genre.SOCIAL_SCIENCE -> R.string.show_genre_social_science
    Genre.STAND_UP -> R.string.show_genre_stand_up
    Genre.COMEDY_TALK -> R.string.show_genre_comedy_talk
    Genre.DOCUMENTARY -> R.string.show_genre_documentary
    Genre.TRAVEL -> R.string.show_genre_travel
    Genre.RELATIONSHIPS -> R.string.show_genre_relationships
    Genre.PHILOSOPHY -> R.string.show_genre_philosophy
    Genre.START_UPS -> R.string.show_genre_start_ups
    Genre.INVESTING -> R.string.show_genre_investing
    Genre.CAREERS -> R.string.show_genre_careers
    Genre.MARKETING -> R.string.show_genre_marketing
    Genre.MIND -> R.string.show_genre_mind
    Genre.FITNESS -> R.string.show_genre_fitness
    Genre.NUTRITION -> R.string.show_genre_nutrition
    Genre.MEDICINE -> R.string.show_genre_medicine
    Genre.LANGUAGES -> R.string.show_genre_languages
    Genre.SELF_IMPROVEMENT -> R.string.show_genre_self_improvement
    Genre.HOW_TO -> R.string.show_genre_how_to
    Genre.SOCCER -> R.string.show_genre_soccer
    Genre.HOCKEY -> R.string.show_genre_hockey
    Genre.BASKETBALL -> R.string.show_genre_basketball
    Genre.RUNNING -> R.string.show_genre_running
    Genre.KIDS_STORIES -> R.string.show_genre_kids_stories
    Genre.KIDS_LEARNING -> R.string.show_genre_kids_learning
    Genre.PARENTING -> R.string.show_genre_parenting
    Genre.DRAMA -> R.string.show_genre_drama
    Genre.SCI_FI -> R.string.show_genre_sci_fi
    Genre.MUSIC_HISTORY -> R.string.show_genre_music_history
    Genre.MUSIC_TALK -> R.string.show_genre_music_talk
    Genre.FILM_REVIEWS -> R.string.show_genre_film_reviews
    Genre.SERIES -> R.string.show_genre_series
    Genre.FILM_HISTORY -> R.string.show_genre_film_history
    Genre.BOOKS -> R.string.show_genre_books
    Genre.FOOD -> R.string.show_genre_food
    Genre.DESIGN -> R.string.show_genre_design
    Genre.FASHION -> R.string.show_genre_fashion
    Genre.VIDEO_GAMES -> R.string.show_genre_video_games
    Genre.CARS -> R.string.show_genre_cars
    Genre.HOME_GARDEN -> R.string.show_genre_home_garden
    Genre.HOBBIES -> R.string.show_genre_hobbies
    Genre.CHRISTIANITY -> R.string.show_genre_christianity
    Genre.ISLAM -> R.string.show_genre_islam
    Genre.JUDAISM -> R.string.show_genre_judaism
    Genre.BUDDHISM -> R.string.show_genre_buddhism
    Genre.SPIRITUALITY -> R.string.show_genre_spirituality
}

/** Every language by the name its speakers use, so that it is found whatever the app is set to. */
internal val ShowLanguage.ownName: String get() = Locale.forLanguageTag(code).let { own -> own.getDisplayLanguage(own).replaceFirstChar { it.titlecase(own) } }
