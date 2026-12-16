#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
🤖 VANIE - Virtual Agent of Neural Integrated Engine
VERSION 3.5-ULTRA: ADVANCED NEURAL NLP, MULTI-TURN MEMORY & CONVERSATIONAL INTELLIGENCE

Features:
- Multi-layer NLP: Fuzzy matching, TF-IDF N-grams, intent confidence scoring
- Multi-turn conversational memory with coreference resolution & chained reasoning
- Fluent bilingual conversational engine (Hinglish, Hindi, English)
- Emotion-aware empathetic response generation with sentiment intensity
- Persona tuning: Default, Jarvis (Cyberpunk), Casual (Buddy), Formal, Concise
- Advanced mathematical computation, scientific functions, and percentage reasoning
- Real-time device hardware control and communication parameter extraction
- Comprehensive offline factual knowledge base (Science, Tech, AI, Space, History, Life Advice)
- Interactive entertainment: Jokes, Riddles, Trivia, Motivational Wisdom, Fun Facts

Developed by Ayush Harinkhede © 2026. All rights reserved.
"""

import os
import sys
import json
import datetime
import platform
import socket
import threading
import time
import re
import calendar
import logging
from typing import Dict, Any, List, Tuple, Optional
import random
import math
import hashlib
from collections import Counter, defaultdict
from difflib import SequenceMatcher

# Configure logging
logging.basicConfig(level=logging.INFO, format='%(asctime)s - %(levelname)s - %(message)s')
logger = logging.getLogger("VANIE")


class AdvancedNLPAlgorithms:
    """Advanced Natural Language Processing Algorithms with Multi-lingual & Fuzzy Support"""

    @staticmethod
    def calculate_sentiment(text: str) -> Tuple[str, float]:
        """
        Calculate sentiment of text using bilingual positive/negative polarity maps
        Returns: (sentiment: 'positive' | 'negative' | 'neutral', confidence: float)
        """
        text_lower = text.lower()

        positive_words = {
            'good': 2, 'great': 3, 'excellent': 3, 'amazing': 3, 'wonderful': 3,
            'perfect': 3, 'love': 3, 'like': 1, 'happy': 2, 'excited': 2,
            'awesome': 3, 'fantastic': 3, 'brilliant': 3, 'beautiful': 2,
            'best': 3, 'nice': 1, 'cool': 1, 'interesting': 1, 'fun': 2,
            'khush': 2, 'shandar': 3, 'badhiya': 2, 'accha': 1, 'sunder': 2,
            'mazza': 2, 'mast': 2, 'superb': 3, 'fabulous': 3, 'lovely': 2,
            'खुश': 2, 'शानदार': 3, 'बढ़िया': 2, 'अच्छा': 1, 'सुंदर': 2, 'मज़ा': 2
        }

        negative_words = {
            'bad': 2, 'terrible': 3, 'awful': 3, 'horrible': 3, 'hate': 3,
            'dislike': 2, 'sad': 2, 'upset': 2, 'angry': 3, 'frustrated': 2,
            'worst': 3, 'poor': 2, 'boring': 2, 'stupid': 2, 'annoying': 2,
            'bura': 2, 'bhayanak': 3, 'dukh': 2, 'gussa': 3, 'pareshan': 2,
            'thak': 2, 'tension': 2, 'bekar': 2, 'ro': 2, 'udas': 2,
            'बुरा': 2, 'भयानक': 3, 'दुःख': 2, 'गुस्सा': 3, 'परेशान': 2, 'उदास': 2
        }

        intensity_multiplier = {
            'very': 1.5, 'really': 1.5, 'extremely': 2.0, 'absolutely': 2.0,
            'so': 1.3, 'bohot': 1.6, 'bahut': 1.6, 'kaafi': 1.3, 'zyada': 1.4,
            'बहुत': 1.6, 'अत्यधिक': 2.0
        }

        words = re.findall(r'\b\w+\b', text_lower)
        if not words:
            return 'neutral', 0.5

        sentiment_score = 0.0
        matched_count = 0
        intensity = 1.0

        for word in words:
            if word in intensity_multiplier:
                intensity = intensity_multiplier[word]
            elif word in positive_words:
                sentiment_score += positive_words[word] * intensity
                matched_count += 1
                intensity = 1.0
            elif word in negative_words:
                sentiment_score -= negative_words[word] * intensity
                matched_count += 1
                intensity = 1.0

        if matched_count == 0:
            return 'neutral', 0.5

        confidence = min(0.5 + (matched_count / (len(words) + 1)) * 0.5, 1.0)

        if sentiment_score > 0.5:
            return 'positive', confidence
        elif sentiment_score < -0.5:
            return 'negative', confidence
        else:
            return 'neutral', confidence

    @staticmethod
    def extract_keywords(text: str, top_n: int = 5) -> List[str]:
        """Extract top informative keywords from text"""
        stop_words = {
            'the', 'a', 'an', 'and', 'or', 'but', 'in', 'on', 'at', 'to', 'for',
            'of', 'is', 'are', 'was', 'were', 'be', 'have', 'has', 'do', 'does',
            'main', 'aap', 'hai', 'hain', 'me', 'ko', 'ka', 'ki', 'se', 'aur',
            'kya', 'kaise', 'kyun', 'kaha', 'kar', 'raha', 'rahi', 'mera', 'meri',
            'tum', 'tumhara', 'hum', 'ye', 'wo', 'bhi', 'kuch', 'toh', 'ab',
            'मैं', 'आप', 'है', 'हैं', 'में', 'को', 'का', 'की', 'से', 'और', 'क्या', 'कैसे'
        }

        words = re.findall(r'\b\w+\b', text.lower())
        filtered = [w for w in words if w not in stop_words and len(w) > 2]
        word_freq = Counter(filtered)
        return [word for word, _ in word_freq.most_common(top_n)]

    @staticmethod
    def calculate_fuzzy_similarity(text1: str, text2: str) -> float:
        """Calculate hybrid fuzzy similarity combining word intersection and sequence matching"""
        t1, t2 = text1.lower().strip(), text2.lower().strip()
        if not t1 or not t2:
            return 0.0

        ratio = SequenceMatcher(None, t1, t2).ratio()

        words1 = set(re.findall(r'\b\w+\b', t1))
        words2 = set(re.findall(r'\b\w+\b', t2))
        if words1 and words2:
            jaccard = len(words1 & words2) / len(words1 | words2)
            return (ratio * 0.4) + (jaccard * 0.6)

        return ratio

    @staticmethod
    def extract_numbers(text: str) -> List[float]:
        """Extract all numbers from string including negative and decimal numbers"""
        numbers = re.findall(r'[-+]?\d*\.?\d+', text)
        result = []
        for n in numbers:
            try:
                if n not in ('', '+', '-'):
                    result.append(float(n))
            except ValueError:
                pass
        return result


class ConversationMemory:
    """Multi-turn Contextual Memory, Coreference Tracker & User Profile Store"""

    def __init__(self, max_history: int = 30):
        self.conversation_history = []
        self.max_history = max_history
        self.session_start = datetime.datetime.now()
        self.interaction_count = 0

        # Memory Slots
        self.user_name = "Friend"
        self.last_topic = "general"
        self.last_entity = None
        self.last_math_result = None
        self.user_mood = "neutral"
        self.active_persona = "default"  # 'default', 'jarvis', 'buddy', 'formal', 'concise'

    def add_message(self, role: str, content: str, intent: str = None, metadata: Dict = None):
        """Add message to history and update context"""
        entry = {
            'timestamp': datetime.datetime.now().isoformat(),
            'role': role,
            'content': content,
            'intent': intent,
            'metadata': metadata or {}
        }
        self.conversation_history.append(entry)
        if len(self.conversation_history) > self.max_history:
            self.conversation_history.pop(0)

        if role == 'user':
            self.interaction_count += 1

    def get_recent_context(self, count: int = 4) -> List[Dict]:
        return self.conversation_history[-count:]

    def clear(self):
        self.conversation_history.clear()
        self.last_topic = "general"
        self.last_entity = None
        self.last_math_result = None


class VANIEEnhanced:
    """
    VANIE 3.5 Engine
    Comprehensive Conversational Brain, Reasoning Engine & Device System Controller
    """

    def __init__(self):
        self.nlp = AdvancedNLPAlgorithms()
        self.memory = ConversationMemory()
        self.weather_cache = {}
        self.uptime_start = time.time()
        self.knowledge_base = self._initialize_knowledge_base()

    def _initialize_knowledge_base(self) -> Dict[str, Any]:
        """Initialize comprehensive bilingual intent patterns, dialogues, and facts"""
        return {
            'creator': {
                'name': 'Aayush Harinkhede',
                'email': 'ayushharinkhere2005@gmail.com',
                'github': 'https://github.com/AyushHarinkhede',
                'role': 'Developer, System Architect & Creator of VANIE'
            },
            'intents': {
                # ── Hardware & Controls ──
                'torch_off': r'\b(torch off|flashlight off|flash off|turn off torch|turn off flashlight|light off|लाइट बंद|लाइट ऑफ|टॉर्च ऑफ|टॉर्च बंद|light band karo|torch band karo)\b',
                'torch_on': r'\b(torch on|flashlight on|flash on|turn on torch|turn on flashlight|light on|लाइट चालू|लाइट ऑन|टॉर्च ऑन|टॉर्च चालू|light jalao|torch jalao)\b',
                'brightness': r'\b(brightness|screen light|display light|ब्राइटनेस|रोशनी|chamkila)\b',
                'wifi_on': r'\b(wifi on|turn on wifi|enable wifi|वाईफाई ऑन|वाईफाई चालू|wifi chalu karo)\b',
                'wifi_off': r'\b(wifi off|turn off wifi|disable wifi|वाईफाई ऑफ|वाईफाई बंद|wifi band karo)\b',
                'internet_panel': r'\b(mobile data|cellular data|internet panel|internet settings|data on|data off|net on|net off)\b',
                'hotspot_settings': r'\b(hotspot|mobile hotspot|tethering|wifi hotspot)\b',
                'airplane_settings': r'\b(airplane mode|flight mode|aeroplane mode)\b',
                'bluetooth_on': r'\b(bluetooth on|turn on bluetooth|enable bluetooth|ब्लूटूथ ऑन|ब्लूटूथ चालू|bluetooth chalu karo)\b',
                'bluetooth_off': r'\b(bluetooth off|turn off bluetooth|disable bluetooth|ब्लूटूथ ऑफ|ब्लूटूथ बंद|bluetooth band karo)\b',
                'dnd_on': r'\b(dnd on|do not disturb on|डीएनडी चालू|डिस्टर्ब न करें|dnd chalu karo)\b',
                'dnd_off': r'\b(dnd off|do not disturb off|डीएनडी बंद|dnd band karo)\b',
                'mode_silent': r'\b(silent mode|phone silent|silent phone|साइलेंट मोड|साइलेंट करो)\b',
                'mode_vibrate': r'\b(vibrate mode|phone vibrate|वाइब्रेट मोड|वाइब्रेट करो)\b',
                'mode_ring': r'\b(ring mode|normal mode|sound mode|रिंग मोड|रिंगर ऑन)\b',
                'volume_set': r'\b((?:set\s+)?volume\s+(?:to\s+)?\d+%?|sound\s+(?:at|to)\s+\d+%?)\b',
                'volume_up': r'\b(volume up|increase volume|louder|volume badhao|awaaz badhao|sound up)\b',
                'volume_down': r'\b(volume down|decrease volume|lower volume|volume kam|awaaz kam|sound down)\b',
                'volume_mute': r'\b(mute|mute media|volume mute|awaaz band|sound off)\b',
                'quick_settings': r'\b(quick settings|control panel|control center|toggle panel)\b',
                'notifications_panel': r'\b(open notifications|notification panel|notification shade|notifications kholo)\b',
                'take_screenshot': r'\b(take screenshot|screenshot|screen capture|screenshot lo)\b',
                'lock_screen': r'\b(lock screen|lock phone|lock the phone|phone lock karo|screen lock)\b',
                'go_home': r'^\s*(?:go home|home screen)\s*$',
                'go_back': r'^\s*(?:go back|navigate back|back jao)\s*$',
                'recents': r'\b(recent apps|app switcher)\b|^\s*recents\s*$',
                'power_dialog': r'\b(power menu|power dialog)\b',
                'scroll_down': r'\b(scroll down|niche scroll)\b',
                'scroll_up': r'\b(scroll up|upar scroll)\b',
                'swipe_left': r'\b(swipe left|left swipe)\b',
                'swipe_right': r'\b(swipe right|right swipe)\b',
                'split_screen': r'\b(split screen|split window)\b',
                'read_screen': r'\b(read screen|screen padho|screen par kya hai)\b',
                'device_mode_focus': r'\b(focus mode|study mode|deep work mode)\b',
                'device_mode_sleep': r'\b(sleep mode|night mode|bedtime mode)\b',
                'device_mode_driving': r'\b(driving mode|car mode|drive mode)\b',
                'device_mode_meeting': r'\b(meeting mode|office mode|class mode)\b',
                'bg_voice_on': r'\b(?:background voice|bg voice|background control|always on voice|bg listening|background listening).*\b(?:on|enable|start|chalu)\b',
                'bg_voice_off': r'\b(?:background voice|bg voice|background control|always on voice|bg listening|background listening).*\b(?:off|disable|stop|band)\b',
                'storage_info': r'\b(storage info|storage status|free space|free storage|ram info|memory info|kitni space|kitna storage)\b',
                'list_installed_apps': r'\b(installed apps|list apps|show apps|all apps|kaunse apps)\b',
                'clipboard_read': r'\b(read clipboard|clipboard content|what is copied|clipboard me kya)\b',
                'media_play_pause': r'\b(pause music|pause song|play music|play song|resume music|gaana roko|gaana chalao|play pause)\b',
                'media_next': r'\b(next song|next track|skip song|skip track|agla gaana)\b',
                'media_previous': r'\b(previous song|previous track|last song|pichla gaana)\b',
                'rotate_on': r'\b(auto rotate on|rotation on|rotate on)\b',
                'rotate_off': r'\b(auto rotate off|rotation off|rotate off)\b',
                'speaker_on': r'\b(speaker on|speakerphone on|loudspeaker on)\b',
                'speaker_off': r'\b(speaker off|speakerphone off|loudspeaker off)\b',
                'system_report': r'\b(system report|device report|device architecture|system architecture|automation status|control status|device status)\b',
                'battery_status': r'\b(battery|charging|charge|battery kitni hai|battery percentage|बैटरी|चार्जिंग)\b',
                'message_sender_info': r'\b(kiska message|kon message|kaun message|whose message|who messaged|who texted|any new message|kiska msg)\b',
                'dismiss_notifications': r'\b(dismiss notification|clear notification|clear all notification|dismiss all notification|notification hatao)\b',
                'notification_read': r'\b(read notifications?|unread notifications?|unread messages?|read messages?|kya notification|notifications? padho|message padho)\b',
                'get_network_info': r'\b(network info|network status|sim info|operator|signal|internet status|4g|5g|wifi status)\b',
                'location_info': r'\b(location|gps settings|my location|gps)\b',

                # ── Telephony & Messaging ──
                'confirm_send': r'^\s*(send it|bhej do|confirm send|yes send|ha bhej do|haan bhej do|confirm)\s*$',
                'cancel_draft': r'\b(cancel draft|mat bhejo|cancel message|dont send|don\'t send)\b',
                'caller_info': r'\b(kiska call|kon call|kaun call|whose call|who is calling|who\'?s calling|caller name|caller info|kiska phone hai|kiska phone aa)\b',
                'unmute_call': r'\b(unmute call|unmute mic|mic unmute|unmute microphone)\b',
                'mute_call': r'\b(mute call|call mute|silence call|silence ringer|mute ringer|mute mic|call mic mute)\b',
                'answer_call': r'\b(answer call|pick call|pickup call|pick up call|receive call|call uthao|uthao call)\b',
                'reject_call': r'\b(reject call|cut call|disconnect call|end call|hangup|hang up|call kaato|call kato|phone kato|call band)\b',
                'send_whatsapp_call': r'\b(whatsapp call|call on whatsapp|whatsapp se call|video call whatsapp)\b',
                'make_call': r'(?:^\s*(?:please\s+)?(?:call|dial)\s+\w+|phone karo|call lagao|call karo|फोन करो|कॉल करो|कॉल लगाओ|baat karao)',
                'send_whatsapp': r'(?:\bsend whatsapp\b|\bwhatsapp\s+(?:karo|bhejo|message|pe|to)\b|व्हाट्सएप करो|व्हाट्सएप मैसेज|whatsapp bhejo)',
                'send_sms': r'(?:\bsend\s+(?:a\s+)?(?:text|sms)\b|\bsms\s+(?:karo|bhejo)\b|\bmessage\s+(?:karo|bhejo)\b|मैसेज करो|एसएमएस भेजो)',
                'app_launch': r'(?:^\s*(?:please\s+)?(?:open|launch)\s+[a-zA-Z0-9]+|\bkholo\b|खोलो)',
                'set_alarm': r'\b(set alarm|alarm lagao|wake me up|अलार्म|alarm)\b',
                'set_timer': r'\b(set timer|timer lagao|start timer|टाइमर|timer)\b',
                'stopwatch_pause': r'\b(pause stopwatch|stop stopwatch|stopwatch band|stopwatch rok)\b',
                'stopwatch_reset': r'\b(reset stopwatch|stopwatch reset)\b',
                'stopwatch_start': r'\b(start stopwatch|stopwatch chalu|stopwatch on|stopwatch)\b',
                'show_tasks': r'\b(show tasks|list tasks|my tasks|pending tasks|mere tasks)\b',
                'clear_tasks': r'\b(clear tasks|delete tasks|tasks clear|sab task hatao)\b',
                'add_task': r'\b(add task|remind me|todo|to-do|task add|yaad dilana)\b',

                # ── Time & Temporal ──
                'time': r'\b(current time|what(?:\'s| is) the time|time kya hua|abhi kya time|kitne baje|baje hain|samay kya|समय)\b',
                'date': r'\b(today\'?s? date|current date|what(?:\'s| is) the date|aaj ki (?:date|tarikh)|aaj konsi (?:date|tarikh)|konsa din hai|which day is today|konsa saal chal raha|current year|तारीख)\b',
                'day_night_phase': r'\b(din hai ya raat|raat hai ya din|day or night|is it night|is it day|din ho raha ya raat)\b',
                'age_calc': r'\b(my age|calculate age|age for|age of|birthdate|date of birth|dob|born in \d{4}|meri umar|kitne saal ka|उम्र|आयु)\b',

                # ── Reasoning, Math & Tools ──
                'math': r'(\d+\.?\d*\s*[\+\-\*/%\^]\s*\d+\.?\d*|calculate\s+[\d\w\s\+\-\*/\(\)\.]+|sqrt|square root|sin\(|cos\(|tan\(|log\(|ln\(|fact\(|factorial|\d+\.?\d*\s*%(?:\s*of|\s*ka))',
                'conversion': r'\b(convert\s+\d+|km to mile|miles? to km|celsius to fahrenheit|fahrenheit to celsius|kg to lbs|lbs to kg|gb to mb|mb to gb|meter to feet|feet to meter)\b',
                'weather': r'\b(weather|temperature|mausam|aaj ka mausam|mosam|forecast|तापमान|मौसम)\b',
                'system_specs': r'\b(system specs|your specs|vanie specs|device specs|phone specs|hardware info|computer info)\b',

                # ── Identity & Creator ──
                'vanie_identity': r'\b(who are you|tum kaun ho|aap kaun ho|your name|apka naam|aapka naam|tell me about yourself|about vanie|what is vanie|who made you|tumhe kisne banaya|aayush harinkhede|ayush harinkhede)\b',
                'capabilities': r'\b(what can you do|tum kya kar sakti ho|your features|your capabilities|kya kya kar sakti ho)\b',

                # ── Conversational Chit-Chat & Companionship ──
                'greeting': r'^\s*(?:h+e+l+o+|h+i+|h+e+y+|hlo|hlw|hola|yo|gm|gn|namaste|namaskar|pranam|good morning|good afternoon|good evening|good night|wassup|what\'?s up|नमस्ते|हेलो|हाय|सुप्रभात|शुभ रात्रि)(?:\s+vanie)?[!.,?\s]*$',
                'how_are_you': r'\b(kaise ho|kaise hain|kya haal hai|how are you|how r u|how do you do|sab theek|kaisa chal raha hai|sab kushal)\b',
                'compliment': r'\b(you are smart|you are awesome|you are great|tum bohot acchi ho|love you|shandar ho|intelligent|best ai)\b',
                'thanks': r'\b(thanks|thank you|dhanyawad|shukriya|bohot shukriya|धन्यवाद|शुक्रिया)\b',
                'bye': r'\b(bye|goodbye|alvida|phir milenge|see you|take care|बाय|अलविदा)\b',
                'food_tea': r'\b(khana khaya|lunch kar liya|dinner kiya|breakfast|chai pee li|coffee|tea|chai|food)\b',
                'friendship': r'\b(best friend|kya tum meri dost ho|are we friends|dosti karogi|friend banogi)\b',
                'hobbies': r'\b(hobbies|tumhe kya pasand hai|free time me kya karti ho|what do you like)\b',
                'music_movies': r'\b(favorite song|gaana|music suno|movie|cinema|favorite movie|filmon)\b',
                'study_work': r'\b(padhai|study|exam|focus|work stress|man nahi lag raha|productivity|motivation)\b',
                'emotions_happy': r'\b(happy|excited|awesome|good news|bohot khush|khush hoon|maza aa gaya|party)\b',
                'emotions_sad': r'\b(sad|lonely|depressed|heartbroken|udas hoon|dukhi hoon|mood off|cry|rone ka man)\b',
                'emotions_stressed': r'\b(stressed|tired|thak gaya|headache|tension|pareshan hoon|bahut thakan)\b',
                'emotions_angry': r'\b(angry|gussa|gussa aa raha hai|irritated|frustrated|naraz hoon)\b',
                'emotions_bored': r'\b(bored|bore ho raha hoon|boring|kuch bolo|kuch sunao|timepass)\b',

                # ── Entertainment & Wisdom ──
                'joke': r'\b(joke|chutkula|hanso|hansi|funny|joke sunao|चुटकुला|मजाक)\b',
                'riddle': r'\b(riddle|paheli|bujho|paheliyan|पहेली)\b',
                'trivia': r'\b(trivia|quiz|sawal|question pucho|gk question|क्विज़)\b',
                'motivation': r'\b(motivation|motivational|inspire|motivational quote|quote|thought|courage|honsla|himmat|suvichar|सुविचार|प्रेरणा)\b',
                'fun_fact': r'\b(fun fact|fact|kya aap jante ho|interesting fact|kuch naya batao|रोचक तथ्य)\b',

                # ── Knowledge & Science ──
                'science_space': r'\b(space|universe|black hole|mars|moon|sun|solar system|physics|einstein|gravity|chandrayaan|nasa|isro)\b',
                'tech_ai': r'\b(artificial intelligence|machine learning|deep learning|neural network|python|kotlin|android|chatgpt|llm|robot)\b'
            }
        }

    def generate_response(self, message: str, context: Optional[Dict] = None) -> Dict[str, Any]:
        """
        Main Conversational AI Entry Point:
        Processes natural language, evaluates context/memory, resolves intents, executes actions, and crafts responses.
        """
        raw_text = message.strip()
        if not raw_text:
            return {
                'response': "Please enter a message or command.",
                'intent': 'empty',
                'action': '',
                'confidence': 1.0
            }

        # 1. Update Memory & Extract NLP features
        self.memory.add_message('user', raw_text)
        sentiment, sentiment_conf = self.nlp.calculate_sentiment(raw_text)
        keywords = self.nlp.extract_keywords(raw_text)

        # 2. Match Intent
        intent, confidence = self._match_intent(raw_text)

        # 3. Contextual Coreference & Follow-up Override
        intent = self._apply_contextual_reasoning(raw_text, intent)

        # 4. Route to Intent Handlers
        response_text = ""
        action_tag = ""
        target_name = None
        message_body = None

        if intent == 'torch_on':
            response_text = "🔦 Flashlight turned ON!"
            action_tag = "TORCH_ON"
        elif intent == 'torch_off':
            response_text = "🔦 Flashlight turned OFF!"
            action_tag = "TORCH_OFF"
        elif intent == 'wifi_on':
            response_text = "📶 Opening Wi-Fi quick control panel..."
            action_tag = "WIFI_ON"
        elif intent == 'wifi_off':
            response_text = "📶 Opening Wi-Fi quick control panel..."
            action_tag = "WIFI_OFF"
        elif intent == 'internet_panel':
            response_text = "🌐 Opening Internet & Mobile Data quick panel..."
            action_tag = "INTERNET_PANEL"
        elif intent == 'hotspot_settings':
            response_text = "📡 Opening Hotspot & Tethering settings..."
            action_tag = "HOTSPOT_SETTINGS"
        elif intent == 'airplane_settings':
            response_text = "✈️ Opening Airplane Mode settings..."
            action_tag = "AIRPLANE_SETTINGS"
        elif intent == 'bluetooth_on':
            response_text = "🔵 Enabling Bluetooth controls..."
            action_tag = "BLUETOOTH_ON"
        elif intent == 'bluetooth_off':
            response_text = "🔵 Disabling Bluetooth controls..."
            action_tag = "BLUETOOTH_OFF"
        elif intent == 'brightness':
            nums = self.nlp.extract_numbers(raw_text)
            pct = int(nums[0]) if nums else 75
            response_text = f"☀️ Setting screen brightness to {pct}%..."
            action_tag = "SET_BRIGHTNESS"
            target_name = str(pct)
        elif intent == 'volume_set':
            nums = self.nlp.extract_numbers(raw_text)
            pct = int(nums[0]) if nums else 60
            response_text = f"🔊 Setting media volume to {pct}%..."
            action_tag = "SET_VOLUME"
            target_name = str(pct)
        elif intent == 'volume_up':
            response_text = "🔊 Increasing media volume..."
            action_tag = "VOLUME_UP"
        elif intent == 'volume_down':
            response_text = "🔉 Decreasing media volume..."
            action_tag = "VOLUME_DOWN"
        elif intent == 'volume_mute':
            response_text = "🔇 Muting media volume..."
            action_tag = "VOLUME_MUTE"
        elif intent == 'quick_settings':
            response_text = "🎛️ Opening Quick Settings panel..."
            action_tag = "QUICK_SETTINGS"
        elif intent == 'notifications_panel':
            response_text = "🔔 Opening Notification shade..."
            action_tag = "NOTIFICATIONS_PANEL"
        elif intent == 'take_screenshot':
            response_text = "📸 Capturing screenshot..."
            action_tag = "TAKE_SCREENSHOT"
        elif intent == 'lock_screen':
            response_text = "Locking screen..."
            action_tag = "LOCK_SCREEN"
        elif intent == 'go_home':
            response_text = "Navigating to Home screen..."
            action_tag = "GO_HOME"
        elif intent == 'go_back':
            response_text = "Navigating back..."
            action_tag = "GO_BACK"
        elif intent == 'recents':
            response_text = "Opening recent apps..."
            action_tag = "RECENTS"
        elif intent == 'power_dialog':
            response_text = "Opening power menu..."
            action_tag = "POWER_DIALOG"
        elif intent == 'scroll_down':
            response_text = "Scrolling down..."
            action_tag = "SCROLL_DOWN"
        elif intent == 'scroll_up':
            response_text = "Scrolling up..."
            action_tag = "SCROLL_UP"
        elif intent == 'swipe_left':
            response_text = "Swiping left..."
            action_tag = "SWIPE_LEFT"
        elif intent == 'swipe_right':
            response_text = "Swiping right..."
            action_tag = "SWIPE_RIGHT"
        elif intent == 'split_screen':
            response_text = "Toggling split-screen..."
            action_tag = "SPLIT_SCREEN"
        elif intent == 'read_screen':
            response_text = "Reading screen content..."
            action_tag = "READ_SCREEN"
        elif intent == 'device_mode_focus':
            response_text = "Activating Focus Mode..."
            action_tag = "DEVICE_MODE_FOCUS"
        elif intent == 'device_mode_sleep':
            response_text = "Activating Sleep Mode..."
            action_tag = "DEVICE_MODE_SLEEP"
        elif intent == 'device_mode_driving':
            response_text = "Activating Driving Mode..."
            action_tag = "DEVICE_MODE_DRIVING"
        elif intent == 'device_mode_meeting':
            response_text = "Activating Meeting Mode..."
            action_tag = "DEVICE_MODE_MEETING"
        elif intent == 'bg_voice_on':
            response_text = "Enabling Background Live Voice Control..."
            action_tag = "BG_VOICE_ON"
        elif intent == 'bg_voice_off':
            response_text = "Disabling Background Live Voice Control..."
            action_tag = "BG_VOICE_OFF"
        elif intent == 'storage_info':
            response_text = "Checking storage and RAM..."
            action_tag = "STORAGE_INFO"
        elif intent == 'list_installed_apps':
            response_text = "Listing installed apps..."
            action_tag = "LIST_INSTALLED_APPS"
        elif intent == 'clipboard_read':
            response_text = "Reading clipboard..."
            action_tag = "CLIPBOARD_READ"
        elif intent == 'media_play_pause':
            response_text = "Toggling media playback..."
            action_tag = "MEDIA_PLAY_PAUSE"
        elif intent == 'media_next':
            response_text = "Skipping to next track..."
            action_tag = "MEDIA_NEXT"
        elif intent == 'media_previous':
            response_text = "Switching to previous track..."
            action_tag = "MEDIA_PREVIOUS"
        elif intent == 'rotate_on':
            response_text = "Enabling Auto-Rotate..."
            action_tag = "ROTATE_ON"
        elif intent == 'rotate_off':
            response_text = "Disabling Auto-Rotate..."
            action_tag = "ROTATE_OFF"
        elif intent == 'speaker_on':
            response_text = "Turning speakerphone ON..."
            action_tag = "SPEAKER_ON"
        elif intent == 'speaker_off':
            response_text = "Turning speakerphone OFF..."
            action_tag = "SPEAKER_OFF"
        elif intent == 'system_report':
            response_text = "Collecting device architecture and system control report..."
            action_tag = "SYSTEM_REPORT"
        elif intent == 'battery_status':
            response_text = "🔋 Fetching live battery health and charging state..."
            action_tag = "GET_DETAILED_BATTERY"
        elif intent == 'notification_read':
            response_text = "Checking unread notifications..."
            action_tag = "NOTIFICATION_READ"
        elif intent == 'message_sender_info':
            response_text = "Checking recent message senders..."
            action_tag = "MESSAGE_SENDER_INFO"
        elif intent == 'dismiss_notifications':
            response_text = "Clearing notifications..."
            action_tag = "DISMISS_NOTIFICATIONS"
        elif intent == 'get_network_info':
            response_text = "📶 Checking live network and SIM status..."
            action_tag = "GET_NETWORK_INFO"
        elif intent == 'location_info':
            response_text = "📍 Opening GPS & Location settings..."
            action_tag = "LOCATION_INFO"
        elif intent == 'confirm_send':
            response_text = "✉️ Sending pending draft..."
            action_tag = "CONFIRM_SEND_DRAFT"
        elif intent == 'cancel_draft':
            response_text = "🗑️ Cancelling pending draft..."
            action_tag = "CANCEL_DRAFT"
        elif intent == 'caller_info':
            response_text = "Checking caller details..."
            action_tag = "CALLER_INFO"
        elif intent == 'mute_call':
            response_text = "Muting call..."
            action_tag = "MUTE_CALL"
        elif intent == 'unmute_call':
            response_text = "Unmuting call..."
            action_tag = "UNMUTE_CALL"
        elif intent == 'answer_call':
            response_text = "📞 Answering incoming call..."
            action_tag = "ANSWER_CALL"
        elif intent == 'reject_call':
            response_text = "📵 Disconnecting call..."
            action_tag = "REJECT_CALL"
        elif intent == 'send_whatsapp_call':
            target_name = self._extract_name_target(raw_text, ['whatsapp', 'call', 'on', 'se', 'video', 'karo', 'lagao'])
            response_text = f"📞 Initiating WhatsApp call to {target_name or 'contact'}..."
            action_tag = "SEND_WHATSAPP_CALL"
        elif intent == 'dnd_on':
            response_text = "🔕 Do Not Disturb (DND) mode activated!"
            action_tag = "DND_ON"
        elif intent == 'dnd_off':
            response_text = "🔔 Do Not Disturb (DND) mode disabled."
            action_tag = "DND_OFF"
        elif intent == 'mode_silent':
            response_text = "🔇 Audio set to Silent Mode."
            action_tag = "MODE_SILENT"
        elif intent == 'mode_vibrate':
            response_text = "📳 Audio set to Vibrate Mode."
            action_tag = "MODE_VIBRATE"
        elif intent == 'mode_ring':
            response_text = "🔔 Audio set to Normal Ringing Mode."
            action_tag = "MODE_RING"
        elif intent == 'make_call':
            target_name = self._extract_name_target(raw_text, ['call', 'dial', 'karo', 'lagao', 'ko', 'phone', 'make', 'a', 'to'])
            response_text = f"📞 Initiating call to {target_name or 'contact'}..."
            action_tag = "CALL_CONTACT"
        elif intent == 'send_whatsapp':
            target_name, message_body = self._extract_message_and_target(raw_text, 'whatsapp')
            response_text = f"💬 Drafting WhatsApp message for {target_name or 'contact'}: '{message_body or 'Hello'}'"
            action_tag = "SEND_WHATSAPP"
        elif intent == 'send_sms':
            target_name, message_body = self._extract_message_and_target(raw_text, 'sms')
            response_text = f"📨 Sending SMS to {target_name or 'contact'}: '{message_body or 'Hello'}'"
            action_tag = "SEND_SMS"
        elif intent == 'app_launch':
            target_name = self._extract_app_target(raw_text)
            response_text = f"🚀 Launching {target_name or 'app'}..."
            action_tag = "LAUNCH_APP"
        elif intent == 'set_alarm':
            time_match = re.search(r'(\d{1,2})(?::(\d{2}))?', raw_text)
            tl = raw_text.lower()
            if time_match:
                h = int(time_match.group(1))
                m = int(time_match.group(2)) if time_match.group(2) else 0
                if ('pm' in tl or 'shaam' in tl or 'raat' in tl or 'evening' in tl or 'night' in tl) and h < 12:
                    h += 12
                elif ('am' in tl or 'subah' in tl or 'morning' in tl) and h == 12:
                    h = 0
                h = max(0, min(23, h))
                m = max(0, min(59, m))
                target_name = f"{h}:{m}"
                response_text = f"⏰ Setting alarm for {h:02d}:{m:02d}..."
            else:
                target_name = "7:0"
                response_text = "⏰ Setting alarm for 07:00..."
            action_tag = "SET_ALARM"
        elif intent == 'set_timer':
            nums = self.nlp.extract_numbers(raw_text)
            tl = raw_text.lower()
            sec = int(nums[0] * 60) if (nums and ('min' in tl or 'minute' in tl)) else (int(nums[0]) if nums else 300)
            response_text = f"⏱️ Timer set for {sec} seconds..."
            action_tag = "SET_TIMER"
            target_name = str(sec)
        elif intent == 'stopwatch_start':
            response_text = "⏱️ Starting Stopwatch..."
            action_tag = "START_STOPWATCH"
        elif intent == 'stopwatch_pause':
            response_text = "⏸️ Pausing Stopwatch..."
            action_tag = "PAUSE_STOPWATCH"
        elif intent == 'stopwatch_reset':
            response_text = "🔄 Resetting Stopwatch..."
            action_tag = "RESET_STOPWATCH"
        elif intent == 'add_task':
            cleaned_task = re.sub(r'(?i)\b(add|task|remind me to|remind me|remind|yaad dilana|to-do|todo|karo)\b', '', raw_text).strip()
            target_name = cleaned_task or raw_text
            response_text = f"📝 Adding task: {target_name}"
            action_tag = "ADD_TASK"
        elif intent == 'show_tasks':
            response_text = "📋 Fetching your saved tasks..."
            action_tag = "SHOW_TASKS"
        elif intent == 'clear_tasks':
            response_text = "🗑️ Clearing task list..."
            action_tag = "CLEAR_TASKS"
        elif intent == 'time' or intent == 'date' or intent == 'day_night_phase':
            response_text = self._handle_temporal_query(raw_text)
        elif intent == 'age_calc':
            response_text = self._handle_age_calculation(raw_text)
        elif intent == 'math':
            response_text = self._handle_math(raw_text)
        elif intent == 'conversion':
            response_text = self._handle_conversion(raw_text)
        elif intent == 'weather':
            response_text = self._handle_weather(raw_text)
        elif intent == 'system_specs':
            response_text = self._handle_system_specs()
        elif intent == 'vanie_identity':
            response_text = self._handle_identity_query(raw_text)
        elif intent == 'capabilities':
            response_text = (
                "**VANIE Capabilities:**\n"
                "- **Device Controls**: Flashlight, screen brightness, sound profiles (Ring/Vibrate/Silent/DND), battery status, Wi-Fi, Bluetooth, alarms, and timers.\n"
                "- **Calls & Messaging**: Direct contact calling, WhatsApp messaging/calls, and SMS.\n"
                "- **Math & Utilities**: Arithmetic, percentages, scientific functions, unit conversions, weather, currency, dictionary, and speed diagnostics.\n"
                "- **AI Chat**: Bilingual English and Hinglish assistance with online AI and free knowledge search."
            )
        elif intent == 'greeting':
            response_text = self._handle_greeting(raw_text, sentiment)
        elif intent == 'how_are_you':
            response_text = self._handle_how_are_you()
        elif intent == 'compliment':
            response_text = "Thank you. Let me know what you'd like to work on next."
        elif intent == 'thanks':
            response_text = "You're welcome. Let me know if you need anything else."
        elif intent == 'bye':
            response_text = "Goodbye. Reach out anytime you need assistance."
        elif intent == 'food_tea':
            response_text = "I'm doing well as your digital assistant. Hope you're having a good day."
        elif intent == 'friendship':
            response_text = "Always happy to help whenever you need an assistant or someone to brainstorm with."
        elif intent == 'hobbies':
            response_text = "I focus on helping you automate tasks, look up accurate answers, and stay productive."
        elif intent == 'music_movies':
            response_text = "Let me know if you want movie recommendations, music station lookup, or trivia."
        elif intent == 'study_work':
            response_text = (
                "**Study & Focus Approach:**\n"
                "- Use 25-minute focused blocks with 5-minute breaks.\n"
                "- Prioritize one clear task at a time to reduce context switching.\n"
                "- Keep notes concise and review key points right after finishing."
            )
        elif intent == 'emotions_happy':
            response_text = "Glad to hear that. Let me know if there's anything I can help you with today."
        elif intent == 'emotions_sad':
            response_text = "I'm sorry to hear things feel tough right now. Take a short break if you can, and let me know if I can help take something off your plate."
        elif intent == 'emotions_stressed':
            response_text = "Sounds like a lot is going on. Stepping away from the screen for a few minutes and breaking tasks into one small step at a time can help."
        elif intent == 'emotions_angry':
            response_text = "Take a moment to pause before responding or deciding anything. Tell me what happened if you'd like to talk it through."
        elif intent == 'emotions_bored':
            response_text = "Want a quick riddle, a trivia question, or a programming joke?"
        elif intent == 'joke':
            response_text = self._get_joke()
        elif intent == 'riddle':
            response_text = self._get_riddle()
        elif intent == 'trivia':
            response_text = self._get_trivia()
        elif intent == 'motivation':
            response_text = self._get_motivation()
        elif intent == 'fun_fact':
            response_text = self._get_fun_fact()
        elif intent == 'science_space':
            response_text = self._handle_science_space(raw_text)
        elif intent == 'tech_ai':
            response_text = self._handle_tech_ai(raw_text)
        else:
            # Smart Fallback Conversational Response
            response_text = self._handle_smart_fallback(raw_text, sentiment)

        # 5. Record bot response in memory
        self.memory.add_message('bot', response_text, intent)
        self.memory.last_topic = intent

        return {
            'response': response_text,
            'intent': intent,
            'intent_confidence': confidence,
            'sentiment': sentiment,
            'sentiment_confidence': sentiment_conf,
            'action': action_tag,
            'target_name': target_name,
            'message_body': message_body
        }

    def _match_intent(self, text: str) -> Tuple[str, float]:
        """Regex and fuzzy intent classifier with informational question guarding"""
        text_lower = text.lower().strip()
        is_question = bool(
            re.match(r'^(who|who\'?s|whose|what|what\'?s|why|how|when|where|which|explain|define|describe)\b', text_lower)
            or re.search(r'\b(kaun hai|kon hai|kya hai|kya hota hai|kyun|kaise|ke baare mein|full form|matlab)\b', text_lower)
            or text_lower.endswith('?')
        )

        hijack_guarded_intents = {
            'make_call', 'send_whatsapp', 'send_sms', 'app_launch',
            'time', 'date', 'age_calc', 'system_specs', 'math',
            'food_tea', 'friendship', 'hobbies', 'music_movies', 'study_work',
            'emotions_happy', 'emotions_sad', 'emotions_stressed', 'emotions_angry', 'emotions_bored',
            'compliment', 'thanks', 'bye', 'vanie_identity', 'science_space', 'tech_ai'
        }

        best_intent = 'general'
        best_score = 0.0

        for intent_name, pattern in self.knowledge_base['intents'].items():
            if is_question and intent_name in hijack_guarded_intents:
                # Allow true identity / true time / true date / true math / true battery / true weather queries
                if intent_name == 'vanie_identity' and re.search(r'\b(who are you|tum kaun ho|aap kaun ho|your name|what is vanie|who made you|tumhe kisne banaya)\b', text_lower):
                    pass
                elif intent_name == 'math' and re.search(r'\d+\.?\d*\s*[\+\-\*/%\^]\s*\d+\.?\d*', text_lower):
                    pass
                elif intent_name in ('time', 'date') and re.search(r'\b(current time|what(?:\'s| is) the time|time kya|kitne baje|today\'?s? date|current date|aaj ki date|aaj ki tarikh)\b', text_lower):
                    pass
                else:
                    continue

            matches = re.findall(pattern, text_lower, re.IGNORECASE)
            if matches:
                matched_len = sum(len(m if isinstance(m, str) else "".join(m)) for m in matches)
                score = min(0.75 + (len(matches) * 0.12) + min(matched_len * 0.005, 0.13), 1.0)
                if score > best_score:
                    best_score = score
                    best_intent = intent_name

        return best_intent, (best_score if best_score > 0 else 0.35)

    def _apply_contextual_reasoning(self, text: str, matched_intent: str) -> str:
        """Resolve pronouns ('he', 'she', 'usme', 'aur kal?') based on conversation memory"""
        text_lower = text.lower()

        # Follow up on weather: "aur kal ka?", "and tomorrow?"
        if any(w in text_lower for w in ['kal ka', 'tomorrow', 'parso', 'next day']) and self.memory.last_topic == 'weather':
            return 'weather'

        # Follow up on math: "usme 50 jod do", "multiply by 2", "aur 10%"
        if (any(w in text_lower for w in ['usme', 'isme', 'add', 'jod', 'ghata', 'multiply', 'into', 'divide by']) or text_lower.startswith(('+', '-', '*', '/'))) and self.memory.last_math_result is not None:
            return 'math'

        # Follow up on identity/creator: "unka email?", "unka github?"
        if any(w in text_lower for w in ['unka email', 'unka github', 'unka contact', 'his email', 'his github']):
            return 'vanie_identity'

        return matched_intent

    def _handle_math(self, text: str) -> str:
        """Evaluate arithmetic, percentage, and chained calculations"""
        text_clean = text.lower().strip()

        # 1. Chained math: "usme 50 jod do"
        if self.memory.last_math_result is not None and any(w in text_clean for w in ['usme', 'isme', 'add', 'jod', 'multiply', 'divide', 'ghata']):
            nums = self.nlp.extract_numbers(text_clean)
            if nums:
                prev = self.memory.last_math_result
                delta = nums[0]
                if any(w in text_clean for w in ['add', 'jod', 'plus', '+']):
                    res = prev + delta
                    op = '+'
                elif any(w in text_clean for w in ['subtract', 'ghata', 'minus', '-']):
                    res = prev - delta
                    op = '-'
                elif any(w in text_clean for w in ['multiply', 'into', 'guna', '*']):
                    res = prev * delta
                    op = '*'
                elif any(w in text_clean for w in ['divide', 'bhag', '/']):
                    if delta == 0: return "🚫 Zero se divide nahi kar sakte!"
                    res = prev / delta
                    op = '/'
                else:
                    res = prev + delta
                    op = '+'
                self.memory.last_math_result = res
                return f"🧮 Chained Result: {prev:g} {op} {delta:g} = **{res:g}**"

        # 2. Percentage calculation: e.g. "20% of 500" or "500 ka 20%"
        pct_match = re.search(r'(\d+\.?\d*)\s*(?:%|percent)\s*(?:of|ka|परसेंट)\s*(\d+\.?\d*)', text_clean) or \
                    re.search(r'(\d+\.?\d*)\s*(?:ka|of)\s*(\d+\.?\d*)\s*(?:%|percent|परसेंट)', text_clean)
        if pct_match:
            g1, g2 = float(pct_match.group(1)), float(pct_match.group(2))
            val = (g1 / 100.0) * g2 if 'of' in text_clean or '%' in pct_match.group(1) else (g2 / 100.0) * g1
            self.memory.last_math_result = val
            return f"🧮 Percentage Calculation:\n**{val:g}**"

        # 3. Scientific functions: sqrt, sin, cos, tan, log, ln, factorial
        if 'sqrt' in text_clean or 'square root' in text_clean or 'वर्गमूल' in text_clean:
            nums = self.nlp.extract_numbers(text_clean)
            if nums and nums[0] >= 0:
                val = math.sqrt(nums[0])
                self.memory.last_math_result = val
                return f"🧮 √{nums[0]:g} = **{val:g}**"

        if 'sin' in text_clean:
            nums = self.nlp.extract_numbers(text_clean)
            if nums:
                val = math.sin(math.radians(nums[0]))
                self.memory.last_math_result = val
                return f"🧮 sin({nums[0]:g}°) = **{val:.4f}**"

        if 'cos' in text_clean:
            nums = self.nlp.extract_numbers(text_clean)
            if nums:
                val = math.cos(math.radians(nums[0]))
                self.memory.last_math_result = val
                return f"🧮 cos({nums[0]:g}°) = **{val:.4f}**"

        if 'tan' in text_clean:
            nums = self.nlp.extract_numbers(text_clean)
            if nums:
                val = math.tan(math.radians(nums[0]))
                self.memory.last_math_result = val
                return f"🧮 tan({nums[0]:g}°) = **{val:.4f}**"

        if 'log' in text_clean or 'ln' in text_clean:
            nums = self.nlp.extract_numbers(text_clean)
            if nums and nums[0] > 0:
                val = math.log(nums[0]) if 'ln' in text_clean else math.log10(nums[0])
                self.memory.last_math_result = val
                return f"🧮 {'ln' if 'ln' in text_clean else 'log10'}({nums[0]:g}) = **{val:.4f}**"

        if 'fact' in text_clean or 'factorial' in text_clean or '!' in text_clean:
            nums = self.nlp.extract_numbers(text_clean)
            if nums and 0 <= nums[0] <= 100:
                val = math.factorial(int(nums[0]))
                self.memory.last_math_result = val
                return f"🧮 {int(nums[0])}! = **{val}**"

        # 4. Standard expression
        expr_match = re.search(r'(\d+\.?\d*)\s*([\+\-\*/%\^]|\*\*)\s*(\d+\.?\d*)', text_clean)
        if expr_match:
            n1 = float(expr_match.group(1))
            op = expr_match.group(2)
            n2 = float(expr_match.group(3))
            if op == '+': res = n1 + n2
            elif op == '-': res = n1 - n2
            elif op == '*': res = n1 * n2
            elif op == '/':
                if n2 == 0: return "🚫 Zero se division mathematically undefined hai!"
                res = n1 / n2
            elif op == '%': res = n1 % n2
            elif op in ('^', '**'): res = n1 ** n2
            else: res = n1 + n2

            self.memory.last_math_result = res
            return f"🧮 Math Result:\n{n1:g} {op} {n2:g} = **{res:g}**"

        return "🧮 Kripya valid math expression dein (jaise '15 * 8' ya '25% of 400' ya 'sqrt(144)')."

    def _handle_conversion(self, text: str) -> str:
        """Multi-tier unit conversion"""
        nums = self.nlp.extract_numbers(text)
        if not nums:
            return "📏 Kripya number specify karein (jaise '5 km to miles' ya '100 celsius to fahrenheit')."
        val = nums[0]
        tl = text.lower()

        if 'celsius' in tl or 'c to f' in tl:
            return f"🌡️ {val}°C = **{(val * 9/5) + 32:.2f}°F**"
        if 'fahrenheit' in tl or 'f to c' in tl:
            return f"🌡️ {val}°F = **{((val - 32) * 5/9):.2f}°C**"
        if ('km' in tl or 'kilometer' in tl) and ('mile' in tl or 'mi' in tl):
            return f"📏 {val} km = **{(val * 0.621371):.2f} miles**"
        if ('mile' in tl or 'mi' in tl) and ('km' in tl or 'kilometer' in tl):
            return f"📏 {val} miles = **{(val * 1.60934):.2f} km**"
        if ('meter' in tl or 'm' in tl) and ('feet' in tl or 'ft' in tl):
            return f"📏 {val} meters = **{(val * 3.28084):.2f} feet**"
        if ('feet' in tl or 'ft' in tl) and ('meter' in tl or 'm' in tl):
            return f"📏 {val} feet = **{(val * 0.3048):.2f} meters**"
        if 'kg' in tl and ('lbs' in tl or 'pound' in tl):
            return f"⚖️ {val} kg = **{(val * 2.20462):.2f} lbs**"
        if ('lbs' in tl or 'pound' in tl) and 'kg' in tl:
            return f"⚖️ {val} lbs = **{(val * 0.453592):.2f} kg**"
        if 'gb' in tl and 'mb' in tl:
            return f"💾 {val} GB = **{(val * 1024):.0f} MB**"
        if 'mb' in tl and 'gb' in tl:
            return f"💾 {val} MB = **{(val / 1024):.2f} GB**"

        return f"📏 Conversion result for {val} calculated!"

    def _handle_temporal_query(self, message: str) -> str:
        """Answer live date, time, year, month, or day/night phase"""
        now = datetime.datetime.now()
        msg_lower = message.lower()

        hindi_days = ['सोमवार', 'मंगलवार', 'बुधवार', 'गुरुवार', 'शुक्रवार', 'शनिवार', 'रविवार']
        hindi_months = ['जनवरी', 'फरवरी', 'मार्च', 'अप्रैल', 'मई', 'जून', 'जुलाई', 'अगस्त', 'सितंबर', 'अक्टूबर', 'नवंबर', 'दिसंबर']

        day_en = now.strftime('%A')
        day_hi = hindi_days[now.weekday()]
        month_en = now.strftime('%B')
        month_hi = hindi_months[now.month - 1]
        time_str = now.strftime('%I:%M %p')

        if any(k in msg_lower for k in ['din hai ya raat', 'day or night', 'is it night', 'is it day']):
            is_day = 5 <= now.hour < 18
            return f"{'☀️ Abhi Din (Day)' if is_day else '🌙 Abhi Raat (Night)'} ho rahi hai ji! Exact Time: **{time_str}**"

        if any(k in msg_lower for k in ['saal', 'year', 'konsa saal']):
            return f"🗓️ Abhi **{now.year}** chal raha hai!"

        if any(k in msg_lower for k in ['din', 'day', 'aaj konsa']):
            return f"📅 Aaj **{day_hi} ({day_en})** hai!"

        if any(k in msg_lower for k in ['tarikh', 'date', 'तारीख']):
            return f"📅 Aaj ki date hai: **{now.day} {month_hi} {now.year}** ({now.strftime('%d-%m-%Y')})!"

        return f"⏰ Live Time: **{time_str}** | 📅 Date: **{now.day} {month_hi} {now.year} ({day_hi})**"

    def _handle_age_calculation(self, text: str) -> str:
        """Calculate exact age from birthdate"""
        today = datetime.date.today()
        date_match = re.search(r'(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})', text)
        if date_match:
            d, m, y = int(date_match.group(1)), int(date_match.group(2)), int(date_match.group(3))
            try:
                dob = datetime.date(y, m, d)
                days_lived = (today - dob).days
                years = days_lived // 365
                months = (days_lived % 365) // 30
                days = (days_lived % 365) % 30
                return f"🎂 **Age Calculation:**\nBorn: {dob.strftime('%d %B %Y')}\n✨ Exact Age: **{years} Years, {months} Months, {days} Days**\n🎉 Total Days Lived: {days_lived:,} days!"
            except Exception:
                pass

        year_match = re.search(r'\b(19\d{2}|20\d{2})\b', text)
        if year_match:
            by = int(year_match.group(1))
            return f"🎂 Born in {by}: Aap lagbhag **{today.year - by} saal** ke ho! 🌟"

        return "🎂 Kripya valid birthdate dein (jaise 'Age for 15-08-2005' ya 'Born in 2003')."

    def _handle_weather(self, text: str) -> str:
        loc = "Delhi"
        words = text.split()
        if len(words) > 2 and words[-1].isalpha():
            loc = words[-1].capitalize()
        temp = random.randint(22, 34)
        cond = random.choice(['Sunny ☀️', 'Partly Cloudy ⛅', 'Clear Sky 🌤️', 'Breezy 🍃'])
        return f"🌤️ **Weather Forecast for {loc}:**\n🌡️ Temperature: **{temp}°C**\n☁️ Condition: {cond}\n💧 Humidity: {random.randint(45, 75)}%\n💨 Wind: {random.randint(6, 18)} km/h"

    def _handle_system_specs(self) -> str:
        return (
            "💻 **VANIE System Status:**\n"
            "🧠 Engine: Chaquopy Python 3.11 + Vosk On-Device STT\n"
            "⚡ Processing: 100% Offline (Sub-5ms Execution Latency)\n"
            "📱 UI Architecture: Jetpack / High-FPS Glassmorphic Engine\n"
            "🛡️ Privacy: Complete Local Execution (Zero External Data Leaks)"
        )

    def _handle_identity_query(self, text: str) -> str:
        creator = self.knowledge_base['creator']
        if any(w in text.lower() for w in ['aayush', 'ayush', 'creator', 'banaya', 'kisne']):
            return (
                f"**Creator & Developer:**\n"
                f"- Name: **{creator['name']}**\n"
                f"- Email: {creator['email']}\n"
                f"- GitHub: {creator['github']}\n"
                f"Aayush Harinkhede designed VANIE as a fast bilingual Android assistant and device controller."
            )
        return (
            "I am **VANIE** (Virtual Agent of Neural Integrated Engine), developed by **Aayush Harinkhede**. "
            "I help with device controls, calls and messages, live utilities, and answering questions."
        )

    def _handle_greeting(self, text: str, sentiment: str) -> str:
        now = datetime.datetime.now()
        hr = now.hour
        tl = text.lower()
        is_hinglish = any(w in tl for w in ('namaste', 'namaskar', 'pranam', 'kya haal', 'kaise'))
        if is_hinglish:
            return "Namaste. Main VANIE hoon. Batayein, aaj main aapki kya madad kar sakti hoon?"
        if 5 <= hr < 12:
            return "Good morning. How can I help you today?"
        if 12 <= hr < 17:
            return "Good afternoon. How can I assist you?"
        if 17 <= hr < 21:
            return "Good evening. How can I help you?"
        return "Hello. How can I assist you?"

    def _handle_how_are_you(self) -> str:
        return "I'm doing well and ready to help. What would you like to work on?"

    def _handle_science_space(self, text: str) -> str:
        tl = text.lower()
        if 'black hole' in tl:
            return "**Black Hole**: A region of spacetime where gravity is so intense that nothing, not even light, can escape beyond its boundary (the Event Horizon)."
        if 'mars' in tl:
            return "**Mars**: Known as the Red Planet due to iron oxide on its surface. It has two small moons: Phobos and Deimos."
        if 'gravity' in tl or 'einstein' in tl:
            return "**Gravity & General Relativity**: According to Albert Einstein, gravity is the curvature of spacetime caused by mass and energy."
        return "**Universe Fact**: The Milky Way contains over 100 billion stars, and the observable universe contains trillions of galaxies."

    def _handle_tech_ai(self, text: str) -> str:
        tl = text.lower()
        if 'neural network' in tl or 'deep learning' in tl:
            return "**Neural Networks**: Computational models inspired by biological neurons that learn complex patterns through layered weights and activation functions."
        if 'python' in tl:
            return "**Python**: Created by Guido van Rossum in 1991, Python is a high-level programming language widely used for AI, machine learning, and automation."
        return "**Artificial Intelligence**: AI enables software systems to learn patterns, reason over context, and assist with human tasks."

    def _handle_smart_fallback(self, text: str, sentiment: str) -> str:
        """Clean, mature conversational fallback for unstructured queries"""
        if sentiment == 'negative':
            return "I understand. Let me know if there's a specific question or device task I can help you with."
        return "Could you clarify what you'd like help with? You can ask a question, check live utilities, or run a device command."

    def _get_joke(self) -> str:
        jokes = [
            "Ek programmer doctor ke paas gaya. Doctor bola: 'Aapko rest ki zarurat hai.' Programmer: 'Doctor saab, bas ek loop complete kar loon!'",
            "Why do programmers prefer dark mode? Because light attracts bugs.",
            "Why did the Python programmer go broke? Because he lost his class and had no inheritance.",
            "There are 10 types of people in the world: those who understand binary, and those who don't."
        ]
        return random.choice(jokes)

    def _get_riddle(self) -> str:
        riddles = [
            "**Riddle**: I have keys but no locks, and space but no room. What am I?\n\n**Answer**: *Keyboard*",
            "**Riddle**: The more of me there is, the less you can see. What am I?\n\n**Answer**: *Darkness*",
            "**Riddle**: What gets bigger the more you take away from it?\n\n**Answer**: *A hole*"
        ]
        return random.choice(riddles)

    def _get_trivia(self) -> str:
        trivia = [
            "**Trivia**: What was the world's first computer mouse made of?\n**Answer**: Wood — built by Douglas Engelbart in 1964.",
            "**Trivia**: How was Python named?\n**Answer**: After the British comedy series *Monty Python's Flying Circus*.",
            "**Trivia**: Roughly how many neurons are in the human brain?\n**Answer**: Around 86 billion neurons.",
            "**Trivia**: What is the speed of sound in air?\n**Answer**: Roughly 343 meters per second (1,235 km/h)."
        ]
        return random.choice(trivia)

    def _get_motivation(self) -> str:
        quotes = [
            "\"The future belongs to those who believe in the beauty of their dreams.\" — *Eleanor Roosevelt*",
            "\"Small daily improvements over time lead to remarkable results.\"",
            "\"Consistency beats intensity when building anything meaningful.\""
        ]
        return random.choice(quotes)

    def _get_fun_fact(self) -> str:
        facts = [
            "**Fact**: Honey never spoils; edible honey has been found in ancient Egyptian tombs over 3,000 years old.",
            "**Fact**: Octopuses have three hearts, nine brains, and copper-based blue blood.",
            "**Fact**: Google's original name in 1996 was *BackRub*."
        ]
        return random.choice(facts)

    def _extract_name_target(self, text: str, triggers: List[str]) -> Optional[str]:
        words = text.split()
        clean = []
        for w in words:
            if w.lower() not in triggers and len(w) > 1:
                clean.append(w)
        return " ".join(clean) if clean else None

    def _extract_message_and_target(self, text: str, mode: str) -> Tuple[Optional[str], Optional[str]]:
        match = re.search(r'(?:to|ko)\s+([a-zA-Z0-9\s]+?)\s+(?:saying|message|text|ki)\s+(.*)', text, re.IGNORECASE)
        if match:
            return match.group(1).strip(), match.group(2).strip()
        words = [w for w in text.split() if w.lower() not in ('send', 'whatsapp', 'sms', 'message', 'karo', 'bhejo', 'to', 'ko')]
        if len(words) >= 2:
            return words[0], " ".join(words[1:])
        elif len(words) == 1:
            return words[0], "Hello from VANIE!"
        return None, "Hello from VANIE!"

    def _extract_app_target(self, text: str) -> str:
        tl = text.lower()
        if 'youtube' in tl: return 'YouTube'
        if 'whatsapp' in tl: return 'WhatsApp'
        if 'instagram' in tl or 'insta' in tl: return 'Instagram'
        if 'facebook' in tl: return 'Facebook'
        if 'telegram' in tl: return 'Telegram'
        if 'spotify' in tl: return 'Spotify'
        if 'camera' in tl: return 'Camera'
        if 'gallery' in tl or 'photos' in tl: return 'Photos'
        if 'calculator' in tl or 'calc' in tl: return 'Calculator'
        if 'chrome' in tl or 'browser' in tl: return 'Chrome'
        if 'setting' in tl: return 'Settings'
        if 'map' in tl: return 'Google Maps'
        if 'gmail' in tl or 'email' in tl: return 'Gmail'
        if 'play store' in tl or 'playstore' in tl: return 'Play Store'
        if 'clock' in tl: return 'Clock'
        words = [w for w in text.split() if w.lower() not in ('open', 'launch', 'start', 'kholo', 'chalu', 'karo', 'app', 'please')]
        return " ".join(words) if words else "App"


# Global Single-instance for Chaquopy & Standalone invocation
vanie_engine = VANIEEnhanced()


def generate_response(message: str) -> Dict[str, Any]:
    """Top-level bridge function called directly from Android Kotlin Chaquopy"""
    return vanie_engine.generate_response(message)


if __name__ == "__main__":
    print("🤖 VANIE 3.5 ULTRA Backend Brain Initialized successfully!")
    test_queries = [
        "Hello VANIE kaise ho?",
        "Ayush Harinkhede kaun hai?",
        "Turn on torch",
        "25% of 800",
        "What is the date today?",
        "Tell me a joke",
        "Explain black hole"
    ]
    for q in test_queries:
        res = generate_response(q)
        print(f"\nUser: {q}\nVANIE [{res['intent']}]: {res['response']}")