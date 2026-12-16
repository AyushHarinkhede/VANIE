package com.vanie.ai.brain

import com.vanie.ai.api.ChatHistoryTurn
import com.vanie.ai.nlp.DetectedLanguage
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

enum class OfflineChatTopic {
    GREETING,
    MORNING_CHECKIN,
    SLEEP_TIME,
    HOW_ARE_YOU,
    WHAT_ARE_YOU_DOING,
    MEAL_CHAI_COFFEE,
    BOREDOM,
    TIRED,
    EMOTIONAL_SUPPORT,
    CELEBRATION,
    STUDY_WORK,
    HEALTH_WELLNESS,
    COMPLIMENT,
    PLANS_SMALLTALK,
    JOKE,
    FACT,
    QUOTE,
    RIDDLE,
    THANKS,
    ACKNOWLEDGEMENT,
    FAREWELL,
    CASUAL_FALLBACK
}

/**
 * Rich, non-repeating offline daily-chat engine for English and Hinglish conversations.
 * Ensures back-to-back identical queries receive fresh, context-aware responses by tracking
 * both recent conversation history and a rolling anti-repeat window.
 */
object VanieOfflineChatEngine {

    private val recentDelivered = ArrayDeque<String>()
    private val rotationCounter = AtomicInteger(0)
    private val lock = Any()

    fun detectTopic(rawQuery: String): OfflineChatTopic? {
        val lower = rawQuery.lowercase(Locale.US).trim().trimEnd('?', '.', '!', ',')
        if (lower.isBlank()) return null

        return when {
            Regex("^(?:good morning|gm|subah ho gayi|uth gaya|uth gayi|just woke up|woke up)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.MORNING_CHECKIN

            Regex("\\b(good night|gn|sone ja raha|sone ja rahi|going to sleep|need to sleep|neend aa rahi|sleepy|sweet dreams|so jaun)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.SLEEP_TIME

            Regex("^(?:hi+|hello+|helo+|hlo|hlw|hey+|hy|hola|yo|namaste|namaskar|pranam|ga|ge)(?:\\s+vanie)?$").matches(lower) ->
                OfflineChatTopic.GREETING

            Regex("\\b(kya kar rahi|kya kar rahe|what are you doing|wyd|busy ho|free ho)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.WHAT_ARE_YOU_DOING

            Regex("^(?:how are you|how r u|hru|how do you do|what's up|whats up|wassup|kaise ho|kaise hain|kya haal|kya haal hai|kya hal|kaisa chal raha hai|sab theek)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.HOW_ARE_YOU

            Regex("\\b(khana khaya|dinner|lunch|breakfast|nashta|nasta|hungry|bhook|bhukh|chai|coffee|tea|khana kha|kuch khaya)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.MEAL_CHAI_COFFEE

            Regex("\\b(bored|bore ho raha|bore ho rahi|boring|timepass|kuch interesting|kya karun|man nahi lag)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.BOREDOM

            Regex("\\b(tired|thak gaya|thak gayi|thakan|exhausted|low energy|drained|susti)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.TIRED

            Regex("\\b(sad|udaas|udas|tension|stressed|stress|anxiety|anxious|mood off|mood kharab|akela|lonely|demotivated|pareshan|dukhi|rona aa raha)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.EMOTIONAL_SUPPORT

            Regex("\\b(happy|khush hoon|khush hu|bahut khush|excited|good news|maza aa gaya|passed|selected|won|celebrate|party)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.CELEBRATION

            Regex("\\b(padhai|padai|study|studying|exam|assignment|coding|office|project|work|kaam|focus nahi|procrastinat)\\b").containsMatchIn(lower) &&
                !Regex("^(?:what|who|why|how|when|where|explain|define)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.STUDY_WORK

            Regex("\\b(gym|workout|exercise|walk|running|jogging|sar dard|headache|pani|water|hydration|health|fitness)\\b").containsMatchIn(lower) &&
                !Regex("^(?:what|who|why|how|when|where|explain|define)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.HEALTH_WELLNESS

            Regex("\\b(you are smart|you'?re smart|you are great|good job|well done|nice vanie|mast hai|bahut acchi|best assistant|love you|pyari|awesome vanie|shabash)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.COMPLIMENT

            Regex("\\b(weekend|aaj ka din|today'?s plan|kya plan|free time|chutti|holiday mood)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.PLANS_SMALLTALK

            Regex("\\b(joke|chutkula|majak|hansaao|hasao|funny)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.JOKE

            Regex("\\b(riddle|paheli)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.RIDDLE

            Regex("\\b(fun fact|interesting fact|fact batao|amazing fact|kuch naya batao)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.FACT

            Regex("\\b(quote|motivation|motivate|inspire|vichar|suvichar)\\b").containsMatchIn(lower) ->
                OfflineChatTopic.QUOTE

            Regex("^(?:thanks|thank you|thanku|thank you so much|thanks a lot|thx|ty|shukriya|dhanyawad|bohot shukriya|bahut dhanyawad)$").matches(lower) ->
                OfflineChatTopic.THANKS

            Regex("^(?:bye|byee|goodbye|good bye|see you|cya|alvida|take care|talk later|phir milenge|fir milenge|ab ho gaya|abb ho gaya|ho gaya|bas itna hi)$").matches(lower) ->
                OfflineChatTopic.FAREWELL

            Regex("^(?:ok|okay|okk|k|kk|hmm|hmmm|hm|accha|acha|theek|theek hai|thik|thik hai|thik h|sahi|sahi hai|nice|cool|great|awesome|good|fine|mast|badhiya|haan|ha|haa|yes|yep|yup|nahi|na|no|nope|haha|hahaha|lol|hehe|oh|ohh|wow|ji|alright|got it|understood|samajh gaya|samajh gayi|done)$").matches(lower) ->
                OfflineChatTopic.ACKNOWLEDGEMENT

            else -> null
        }
    }

    fun generateReply(
        topic: OfflineChatTopic,
        language: DetectedLanguage,
        userName: String? = null,
        userCity: String? = null,
        history: List<ChatHistoryTurn> = emptyList(),
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): String {
        val cleanName = userName?.trim()?.takeIf { it.isNotBlank() && !it.equals("Friend", ignoreCase = true) }
        val hiName = if (cleanName != null) " $cleanName" else ""
        val enName = if (cleanName != null) ", $cleanName" else ""
        val cityNoteHi = userCity?.trim()?.takeIf { it.isNotBlank() }?.let { " $it me" }.orEmpty()
        val isHi = language == DetectedLanguage.HINGLISH

        val candidates: List<String> = when (topic) {
            OfflineChatTopic.GREETING -> {
                val timeWordHi = when (hourOfDay) {
                    in 5..11 -> "Good morning"
                    in 12..16 -> "Good afternoon"
                    in 17..20 -> "Good evening"
                    else -> "Hello"
                }
                if (isHi) listOf(
                    "$timeWordHi$hiName. Main VANIE hoon—batayein aaj kya kaam karna hai?",
                    "Namaste$hiName. Sab set hai, bataiye kis cheez me madad karun?",
                    "Haan ji$hiName, main sun rahi hoon. Koi command deni hai ya baat karni hai?",
                    "Hey$hiName. Offline aur online dono modes ready hain—shuru karein?",
                    "Hello$hiName. Aaj ka schedule kaisa chal raha hai? Batayein kya help chahiye.",
                    "Namaskar$hiName. Device control, calls, ya casual chat—jo bolein ready hoon."
                ) else listOf(
                    "$timeWordHi$enName. Ready whenever you are—what's on your mind?",
                    "Hello$enName. VANIE here—want to run a command or chat?",
                    "Hey$enName. All systems are standing by. How can I help right now?",
                    "Hi$enName. Good to hear from you—what should we tackle first?",
                    "Greetings$enName. Tell me what you need—device control, updates, or quick answers.",
                    "Hey there$enName. Ready to assist hands-free or by text."
                )
            }

            OfflineChatTopic.MORNING_CHECKIN -> if (isHi) listOf(
                "Good morning$hiName. Nayi shuruat ke liye ready? Chahein to Focus Mode ya aaj ke tasks set kar dun.",
                "Subah bakhair$hiName. Ek glass pani pi lijiye aur batayein aaj ka pehla kaam kya hai.",
                "Good morning$hiName. Aaj ka din productive banate hain—alarm off karna ho ya schedule banana ho to batayein.",
                "Uth gaye$hiName? Badhiya. Agar chaho to brightness badha dun ya aaj ki news suna dun."
            ) else listOf(
                "Good morning$enName. Fresh start today—want me to check your weather, tasks, or set a focus timer?",
                "Morning$enName. Grab some water, take a deep breath, and let me know your top priority today.",
                "Good morning$enName. Hope you slept well—ready when you want to plan the day.",
                "Rise and shine$enName. I can adjust your brightness, read notifications, or map out a morning sprint."
            )

            OfflineChatTopic.SLEEP_TIME -> if (isHi) listOf(
                "Good night$hiName. Agar bolein to main Sleep Mode chalu kar dun—DND on aur brightness low ho jayegi.",
                "Aaram kijiye$hiName. Kal ke liye alarm lagana ho ya phone silent karna ho to bas bol dijiye.",
                "Shubh ratri$hiName. Screen time kam karke acchi neend lijiye—kal subah milte hain.",
                "Neend aa rahi hai to rest kijiye$hiName. Phone ko Night/Sleep mode par daalne ke liye bas 'sleep mode' bol dein."
            ) else listOf(
                "Good night$enName. Rest well—just say 'sleep mode' if you want me to dim brightness and enable DND.",
                "Time to recharge$enName. Want me to set a morning alarm before you head to sleep?",
                "Sleep well$enName. Put the screen aside for tonight and reach out tomorrow morning.",
                "Good night$enName. Switching off notifications with DND can help you get deeper rest."
            )

            OfflineChatTopic.HOW_ARE_YOU -> if (isHi) listOf(
                "Main bilkul badhiya hoon$hiName. Aap batayein$cityNoteHi aaj din kaisa ja raha hai?",
                "Sab first-class chal raha hai$hiName. Mere circuits active hain—aapka mood kaisa hai aaj?",
                "Bilkul theek hoon$hiName, thank you poochne ke liye. Aap sunaiye, kaam kaisa chal raha hai?",
                "Ekdum mast$hiName. Main hamesha ready rehti hoon—aaj kuch naya plan hai kya?",
                "Badhiya hoon$hiName. Aapki awaz sunke accha laga—batayein aaj kis cheez me madad chahiye?"
            ) else listOf(
                "Doing great$enName, thanks for asking. How is your day treating you so far?",
                "All systems running smoothly$enName. How are things going on your end?",
                "Feeling sharp and ready to help$enName. What have you been up to today?",
                "I'm doing well$enName. Anything exciting or tricky on your plate today?",
                "Solid as ever$enName. Ready for quick commands, live info, or a relaxed chat."
            )

            OfflineChatTopic.WHAT_ARE_YOU_DOING -> if (isHi) listOf(
                "Bas aapki baat sunne aur phone handle karne ke liye standby par hoon$hiName. Aap kya kar rahe hain?",
                "Apne offline aur live sensors check kar rahi thi$hiName. Batayein kya kaam hai?",
                "Aapke agle command ya sawaal ka intezaar kar rahi hoon$hiName. Chai-paani ho gaya?",
                "System aur notifications par nazar rakhe hue hoon$hiName, taaki aapko baar-baar phone na dekhna pade."
            ) else listOf(
                "Standing by for your voice or text commands$enName. What are you working on?",
                "Keeping an eye on device controls and ready for whatever you need next$enName.",
                "Just organizing thoughts and staying ready to assist$enName. What's happening on your side?",
                "Waiting for your next cue$enName—want to check something or run a quick routine?"
            )

            OfflineChatTopic.MEAL_CHAI_COFFEE -> if (isHi) listOf(
                "Main to digital assistant hoon, bijli aur code se chalti hoon$hiName—par aap time par healthy khana zarur khayein.",
                "Chai ya coffee ka break banta hai$hiName. Kaam ke beech 5 minute ka pause mind fresh kar deta hai.",
                "Bhook lagi hai to pehle kuch accha kha lijiye$hiName—agar kisi dish ki recipe chahiye to bas naam bata dein.",
                "Chai time best hota hai$hiName. Aapne breakfast ya lunch kar liya ya abhi baaki hai?",
                "Digital fuel full hai mera$hiName. Aap bataiye aaj kya special khane ka plan hai?"
            ) else listOf(
                "I run on code and battery rather than food$enName, though a good tea or coffee break always sounds smart.",
                "If you're hungry, don't skip a proper meal$enName. Ask me for any recipe if you want cooking ideas!",
                "Coffee or chai breaks keep focus sharp$enName. Want me to set a 10-minute break timer?",
                "Take a proper break and refuel$enName—I'll hold down the fort while you eat."
            )

            OfflineChatTopic.BOREDOM -> if (isHi) listOf(
                "Bore ho rahe hain$hiName? Chalo ek smart paheli solve karte hain ya koi mast fun fact sunaun?",
                "Boredom door karne ke 3 options: 1) Ek joke suno, 2) YouTube par apna favorite gaana chalwao, 3) 10 minute walk par jao.",
                "Agar free hain to kuch creative try karte hain$hiName—koi riddle poochun ya live radio station lagwa dun?",
                "Aisa lag raha hai break ki zarurat hai$hiName. Bolen to YouTube ya Spotify khol dun, ya ek trivia game khele?"
            ) else listOf(
                "Feeling bored$enName? We can run a quick riddle, share a wild science fact, or launch your favorite music app.",
                "Let's break the boredom$enName—say 'tell me a joke', 'give me a riddle', or ask me to open YouTube or Spotify.",
                "A quick change of pace helps$enName: try a 10-minute stretch, grab water, or ask me for a fresh brain teaser.",
                "I've got plenty of trivia, riddles, and ideas offline$enName—just say which one sounds fun."
            )

            OfflineChatTopic.TIRED -> if (isHi) listOf(
                "Lagta hai aaj kaafi mehnat ho gayi$hiName. 15 minute aankhein band karke power nap le lijiye—chahein to timer laga dun.",
                "Thakan me screen brightness thodi kam rakhna aaram deta hai$hiName. Bolen to brightness 30% kar dun?",
                "Thoda pani piyein aur shoulders stretch karein$hiName. Aaram karna bhi productivity ka hissa hai.",
                "Jab body rest maange to sunna chahiye$hiName. Koi urgent kaam ho to main calls aur messages manage kar lungi."
            ) else listOf(
                "Sounds like you've had a heavy stretch$enName. Want me to set a 15-minute power-nap timer and enable DND?",
                "Take it easy for a bit$enName—lowering screen brightness and resting your eyes for 10 minutes makes a huge difference.",
                "Drink some water and step away from the screen briefly$enName. Let me know if you want Sleep Mode on.",
                "Rest is part of staying sharp$enName. I can silence notifications while you recharge."
            )

            OfflineChatTopic.EMOTIONAL_SUPPORT -> if (isHi) listOf(
                "Main samajh sakti hoon$hiName. Har din ek jaisa nahi hota—ek gehri saans lein, thoda break lein, sab dheere-dheere sort ho jayega.",
                "Jab tension zyada lage to sirf agle ek chhote step par dhyan dein$hiName. Agar baat karni ho to main yahin sun rahi hoon.",
                "Aap akele nahi hain$hiName. Mood halka karne ke liye thodi walk, apna pasandida music, ya kisi close friend se baat try karein.",
                "Koi baat nahi agar aaj mood off hai$hiName. Khud par zyada pressure mat daalein—aaj thoda light kaam aur rest rakhein.",
                "Bura waqt aur stress permanent nahi hota$hiName. Chahein to Focus ya Quiet mode on kar dun taaki shanti mile?"
            ) else listOf(
                "I hear you$enName. Tough days happen—take a slow breath and give yourself permission to pause for a few minutes.",
                "When everything feels heavy at once, focus on just one small step$enName. I'm right here if you want to talk it out.",
                "Don't carry all the pressure in one go$enName. Stepping outside for fresh air or calling someone you trust can really help.",
                "It's okay to have an off day$enName. Want me to put your phone on DND and play something calming?",
                "You've handled difficult days before and you'll get through this too$enName. Take it one minute at a time."
            )

            OfflineChatTopic.CELEBRATION -> if (isHi) listOf(
                "Bahut badhiya$hiName! Ye sunkar dil khush ho gaya—aapki mehnat rang la rahi hai.",
                "Mubarak ho$hiName! Isi positive energy ko banaye rakhein aur aaj khud ko thoda treat zarur dein.",
                "Shaandaar news hai$hiName! Acchi jeet celebrate karni chahiye—batayein aaj celebration ka kya plan hai?",
                "Zabardast$hiName! Consistency aur mehnat hamesha pay off karti hai."
            ) else listOf(
                "That's awesome news$enName! Congratulations—enjoy the moment, you earned it.",
                "Love hearing good news$enName! Keep that momentum going.",
                "Well deserved$enName! Take a moment to celebrate the win properly.",
                "Fantastic$enName! Hard work really does show up when it counts."
            )

            OfflineChatTopic.STUDY_WORK -> if (isHi) listOf(
                "Chalo deep focus lagate hain$hiName: 25 minute ka Pomodoro timer set karun aur Focus Mode chalu kar dun?",
                "Agar kaam bada lag raha hai to usse 3 chhote tasks me tod lo$hiName—pehle bas 10 minute start karo, flow apne aap ban jayega.",
                "Distractions hatane ke liye 'Focus mode' bol dijiye$hiName—DND on aur notifications mute ho jayengi.",
                "Coding ya study me break lena bhi zaruri hai$hiName. Har 45 minute me 5 minute paani aur stretch ke liye rakho."
            ) else listOf(
                "Let's lock in$enName—say 'focus mode' to silence distractions, or ask me for a 25-minute Pomodoro timer.",
                "Break big work into one tiny 10-minute task$enName. Starting is usually the hardest part; momentum follows fast.",
                "Need a structured checklist? Tell me 'add task ...' to track your next study or coding milestone.",
                "Stay steady$enName—hydrate, silence noisy apps, and tackle the hardest item while your focus is fresh."
            )

            OfflineChatTopic.HEALTH_WELLNESS -> if (isHi) listOf(
                "Health sabse pehle$hiName. Agar sar dard ya thakan ho rahi hai to pani piyein aur 10 minute screen se door rahein.",
                "Workout ya walk ke liye ja rahe hain to badhiya hai$hiName—consistent daily movement mood aur focus dono boost karta hai.",
                "Aaj kitna paani piya$hiName? Har 1–2 ghante me ek glass paani lena energy stable rakhta hai.",
                "Fitness routine solid rakho$hiName—chahein to workout timer ya alarm set kar dun."
            ) else listOf(
                "Taking care of your health pays off every single day$enName. Keep water nearby and protect your sleep.",
                "Even a brisk 15-minute walk resets focus and clears brain fog$enName.",
                "If you're heading for a workout, want me to launch your music app or start the stopwatch?",
                "Stay hydrated and give your eyes a 20-second screen break every 20 minutes$enName."
            )

            OfflineChatTopic.COMPLIMENT -> if (isHi) listOf(
                "Thank you$hiName! Aapke saath kaam karke mujhe bhi accha lagta hai—batayein next kya karna hai?",
                "Shukriya$hiName. Main koshish karti hoon ki har baar aapko aur tez aur behtar help de sakun.",
                "Aapka bharosa hi meri sabse badi strength hai$hiName. Hamesha ready hoon aapke liye.",
                "Dhanyawad$hiName! Chaliye aage bhi isi tarah smartly kaam karte hain."
            ) else listOf(
                "Thank you$enName—glad I could be genuinely useful!",
                "Appreciate that$enName. Always aiming to stay fast, accurate, and helpful.",
                "Thanks$enName! Just let me know whenever you want to tackle the next task.",
                "Kind of you to say$enName. Happy to keep things running smoothly for you."
            )

            OfflineChatTopic.PLANS_SMALLTALK -> if (isHi) listOf(
                "Weekend ya free time me thoda rest, apni pasand ka music, aur koi ek chhota pending kaam niptana best rehta hai$hiName.",
                "Aaj ka din smooth rakhein$hiName—koi reminder ya task add karna ho to bas bol dein.",
                "Badiya plan banate hain$hiName: pehle zaruri kaam finish, phir guilt-free chill time."
            ) else listOf(
                "A balanced day mixes one meaningful goal with guilt-free downtime$enName. Want to add a task or set a reminder?",
                "Keep today light and intentional$enName—let me know if you want to check local weather or set a timer.",
                "Sounds like a good time to recharge or learn something fun$enName."
            )

            OfflineChatTopic.JOKE -> jokesPool(isHi)
            OfflineChatTopic.FACT -> factsPool(isHi)
            OfflineChatTopic.QUOTE -> quotesPool(isHi)
            OfflineChatTopic.RIDDLE -> riddlesPool()

            OfflineChatTopic.THANKS -> if (isHi) listOf(
                "Aapka swagat hai$hiName. Batayein aur kis cheez me madad chahiye?",
                "Koi baat nahi$hiName, main hamesha madad ke liye ready hoon.",
                "Most welcome$hiName. Aur koi command ya sawaal ho to bol dein.",
                "Khushi hui madad karke$hiName. Aage kya karna hai?",
                "Anytime$hiName! Jab zarurat ho bas pooch lijiye."
            ) else listOf(
                "You're welcome$enName. Let me know if you need anything else.",
                "Happy to help$enName! What would you like to do next?",
                "Anytime$enName. Ready whenever you have another task or question.",
                "Glad that helped$enName. Anything else on your list?",
                "My pleasure$enName. Just say the word if you need something else."
            )

            OfflineChatTopic.ACKNOWLEDGEMENT -> if (isHi) listOf(
                "Samajh gayi$hiName. Jab bhi koi naya kaam ya sawaal ho, bas bol dein.",
                "Bilkul theek$hiName. Main yahin active hoon—aage batayein kya karna hai?",
                "Done$hiName. Agli command ya topic ke liye ready hoon.",
                "Sahi hai$hiName. Kuch aur check karna ho ya phone control karna ho to batayein.",
                "Noted$hiName. Aap jab chahein baat continue kar sakte hain."
            ) else listOf(
                "Got it$enName. Let me know whenever you're ready for the next step.",
                "Sounds good$enName. I'm right here if you need anything else.",
                "Understood$enName. Feel free to throw another command or question my way.",
                "Alright$enName, standing by for whatever comes next.",
                "Noted$enName. What should we look at next?"
            )

            OfflineChatTopic.FAREWELL -> if (isHi) listOf(
                "Alvida$hiName. Apna khayal rakhein—jab zarurat ho phir bula lijiyega.",
                "Theek hai$hiName, phir milenge. Aapka din shubh rahe!",
                "Bye$hiName! Main standby par rahungi—jab bhi madad chahiye bas VANIE bol dein.",
                "Take care$hiName. Aapse baat karke accha laga, phir milte hain."
            ) else listOf(
                "Goodbye$enName. Take care and reach out anytime you need me.",
                "See you soon$enName. I'll be right here whenever you want to pick back up.",
                "Signing off for now$enName—have a great rest of your day!",
                "Catch you later$enName. Tap the mic anytime you need a hand."
            )

            OfflineChatTopic.CASUAL_FALLBACK -> if (isHi) listOf(
                "Samajh rahi hoon$hiName. Agar aap is baare me aur detail share karein to main behtar madad kar paungi.",
                "Acchi baat hai$hiName. Kya aap chahte hain ki main is par koi task add karun ya kuch search karun?",
                "Main dhyan se sun rahi hoon$hiName—aage batayein isme aapko kya chahiye?",
                "Interesting baat hai$hiName. Offline mode me bhi main device control, tasks, math, aur daily chat handle kar sakti hoon."
            ) else listOf(
                "I hear you$enName. Tell me a bit more about what you'd like to do with that.",
                "Interesting point$enName. Want me to note it as a task, or explore it further?",
                "Got it$enName—feel free to share more context or give me a device command.",
                "I'm listening$enName. Let me know if you want a quick answer, calculation, or device action."
            )
        }

        return pickNonRepeating(candidates, history)
    }

    fun generateVoiceClosingGreeting(language: DetectedLanguage, userName: String? = null): String {
        val cleanName = userName?.trim()?.takeIf { it.isNotBlank() && !it.equals("Friend", ignoreCase = true) }
        val candidates = if (language == DetectedLanguage.HINGLISH) {
            val n = if (cleanName != null) " $cleanName" else ""
            listOf(
                "Aapka swagat hai$n. Voice chat band kar rahi hoon—jab bhi zarurat ho mic tap kar dijiyega. Phir milenge!",
                "Theek hai$n, abhi ke liye voice listening band kar rahi hoon. Apna khayal rakhein, phir milte hain!",
                "Shukriya$n, aapse baat karke accha laga. Voice mode off kar diya hai—bye!"
            )
        } else {
            val n = if (cleanName != null) ", $cleanName" else ""
            listOf(
                "You're welcome$n! Turning off live voice chat now—tap the mic anytime you need me. Goodbye!",
                "All set$n. Closing voice mode now—have a great time ahead, see you soon!",
                "Glad I could help$n! Ending live listening now—bye for now!"
            )
        }
        return pickNonRepeating(candidates, emptyList())
    }

    private fun pickNonRepeating(candidates: List<String>, history: List<ChatHistoryTurn>): String {
        if (candidates.isEmpty()) return "Ready to help."
        if (candidates.size == 1) return candidates.first()

        val recentFromHistory = history
            .filter { !it.role.equals("user", ignoreCase = true) }
            .takeLast(6)
            .map { it.text.trim() }
            .toSet()

        synchronized(lock) {
            val blocked = recentFromHistory + recentDelivered
            val fresh = candidates.filter { it.trim() !in blocked }
            val pool = if (fresh.isNotEmpty()) fresh else {
                val lastSingle = recentDelivered.lastOrNull()
                candidates.filter { it.trim() != lastSingle }.ifEmpty { candidates }
            }
            val idx = Math.floorMod(rotationCounter.getAndIncrement(), pool.size)
            val chosen = pool[idx]
            recentDelivered.addLast(chosen.trim())
            while (recentDelivered.size > 14) {
                recentDelivered.removeFirst()
            }
            return chosen
        }
    }

    private fun jokesPool(isHi: Boolean): List<String> = if (isHi) listOf(
        "Ek programmer ne apni wife se kaha: 'Market se 1 bread lana, agar ande milein to 6 lana.' Wo 6 bread le aayi aur boli: 'Ande mil rahe the!'",
        "Teacher: 'Tumhara homework kahan hai?' Student: 'Sir, cloud par upload kiya tha, par aaj mausam kharab hai to download nahi ho raha.'",
        "Dost: 'Bhai tera phone itna hang kyun hota hai?' Main: 'Memory full hai bhai, bilkul meri tarah jab exam aata hai.'",
        "Doctor: 'Aapko aaram ki zarurat hai, phone kam chalao.' Patient: 'Par doctor sahab, alarm bhi to phone me hi lagana padta hai!'",
        "Developer ka sabse bada jhooth: 'Bas 5 minute ka kaam hai, bug abhi fix kar deta hoon.'",
        "Wi-Fi slow ho to insaan ko realize hota hai ki ghar me aur bhi log rehte hain."
    ) else listOf(
        "Why do programmers prefer dark mode? Because light attracts bugs.",
        "A SQL query walks into a bar, walks up to two tables, and asks: 'Can I join you?'",
        "Why did the developer go broke? Because he used up all his cache.",
        "There are only 10 kinds of people in the world: those who understand binary and those who don't.",
        "How many programmers does it take to change a light bulb? None—that's a hardware problem.",
        "My phone battery lasts longer when I forget where I left it."
    )

    private fun factsPool(isHi: Boolean): List<String> = if (isHi) listOf(
        "Fun fact: Octopus ke paas 3 dil (hearts) aur 9 dimaag hote hain—aur unka khoon neela hota hai.",
        "Fun fact: Shukra grah (Venus) par ek din uske ek saal se bhi bada hota hai kyunki wo bahut dheere ghoomta hai.",
        "Fun fact: Honey (shahad) kabhi kharab nahi hota—hazaaron saal purana shahad bhi khane layak mil chuka hai.",
        "Fun fact: Duniya ka pehla computer mouse 1964 me lakdi (wood) ka bana tha aur usme sirf ek button tha.",
        "Fun fact: Insan ka dimaag lagbhag 20 watt ki power par chalta hai—ek chhote LED bulb se thoda zyada, phir bhi supercomputer se zyada smart hai."
    ) else listOf(
        "Octopuses have three hearts, nine brains, and blue copper-based blood.",
        "A single day on Venus is longer than a full year on Venus because it spins extremely slowly.",
        "Archaeologists have found 3,000-year-old pots of honey in Egyptian tombs that are still completely edible.",
        "Bananas are botanically berries, while strawberries are not.",
        "Sharks existed on Earth before trees and even before Saturn's rings formed."
    )

    private fun quotesPool(isHi: Boolean): List<String> = if (isHi) listOf(
        "Chhote-chhote roz ke kadam hi ek din bada badlav laate hain—aaj bas shuruat kijiye.",
        "Perfection ka intezaar mat karo; jo aapke paas abhi hai usse kaam shuru karo aur roz behtar bano.",
        "Mushkil waqt insaan ko todne nahi, balki uski asli taqat dikhane aata hai.",
        "Consistency talent ko bhi hara deti hai jab talent mehnat karna chhod de.",
        "Focus us cheez par rakho jo aapke control me hai—baaki sab apne aap line par aa jayega."
    ) else listOf(
        "Small consistent steps every day beat intense bursts once a month.",
        "Discipline is choosing between what you want right now and what you want most.",
        "Action cures fear; clarity comes from doing, not overthinking.",
        "Don't wait for the perfect moment—start where you are and refine along the way.",
        "Your future self is built by the quiet habits you practice today."
    )

    private fun riddlesPool(): List<String> = listOf(
        "What has keys, no locks, space, and no room? (Answer: A keyboard.)",
        "The more you take away from me, the bigger I get. What am I? (Answer: A hole.)",
        "I speak without a mouth and hear without ears. I have nobody, yet I come alive with wind. What am I? (Answer: An echo.)",
        "What can travel around the world while staying in a corner? (Answer: A postage stamp.)",
        "What gets wetter the more it dries? (Answer: A towel.)"
    )
}
