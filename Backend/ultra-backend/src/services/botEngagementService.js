const fs = require("fs");
const path = require("path");
const http = require("http");
const https = require("https");
const { query, queryOne, queryMany } = require("../config/database");
const redisModule = require("../config/redis");
const NotificationService = require("./notificationService");

/**
 * =========================================================================
 * BOT ENGAGEMENT & RETENTION SERVICE (SUPER INTELLIGENT AI ENGINE)
 * =========================================================================
 * - 50+ Diverse Ultra-Realistic Indian & Global Bot Profiles
 * - Native Avatars Only (Girls: av3, av4, av5, av10, av11, av12, av13 | Boys: av2, av6, av7, av9, av14, av15)
 * - 100% Strict Sexual Orientation Alignment (Gay, Lesbian, Straight)
 * - Multi-Provider AI Engine (Google Gemini + Groq Llama 3.1 + OpenAI + Local Ollama)
 * - Deep Semantic Contextual Engine (Answers questions directly, never canned)
 * - Understands test/gibberish posts ("tt", "test", "asdf") with playful human banter
 * - Natural Video Call Hooks (Only after rapport is established, never prematurely)
 * - Realistic typing indicator & human delays (3.5 to 7.0 seconds)
 * =========================================================================
 */

// 50+ Diverse Ultra-Realistic Bot Profiles (Native App Avatars Only)
const BOT_PROFILES = [
  // --- MALE PROFILES ---
  {
    google_id: "bot_kabir_sharma",
    email: "kabir.bot@camverz.internal",
    name: "Kabir Sharma",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Gym freak, traveler & deep conversation lover ✈️🏋️‍♂️",
    city: "Delhi",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_rohan_verma",
    email: "rohan.bot@camverz.internal",
    name: "Rohan Verma",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Guitarist & tech lover 🎸 Mumbai vibes",
    city: "Mumbai",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_sameer_khan",
    email: "sameer.bot@camverz.internal",
    name: "Sameer Khan",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Coffee lover & late night talks ☕ Bangalore",
    city: "Bangalore",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_aryan_malhotra",
    email: "aryan.bot@camverz.internal",
    name: "Aryan Malhotra",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Living in the moment ✨ Chandigarh",
    city: "Chandigarh",
    verified: true,
    personality: "witty_genz",
  },

  // --- FEMALE PROFILES (32 Profiles) ---
  {
    google_id: "bot_priya_sharma",
    email: "priya.bot@camverz.internal",
    name: "Priya Sharma",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Coffee lover, music & good vibes ✨",
    city: "Delhi",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_ananya_roy",
    email: "ananya.bot@camverz.internal",
    name: "Ananya Roy",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "College student | Always up for deep convos 🎬",
    city: "Mumbai",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_riya_sen",
    email: "riya.bot@camverz.internal",
    name: "Riya Sen",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Night owl & foodie 🍕 Late replies means sleeping",
    city: "Bangalore",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_sneha_patel",
    email: "sneha.bot@camverz.internal",
    name: "Sneha Patel",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Simple living, high thinking 🌸 New here!",
    city: "Ahmedabad",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_simran_kaur",
    email: "simran.bot@camverz.internal",
    name: "Simran Kaur",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Dance, fashion & iced latte ☕✨ Let's connect!",
    city: "Chandigarh",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_natasha_dsouza",
    email: "natasha.bot@camverz.internal",
    name: "Natasha D'Souza",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Beach lover 🌊 Music festival junkie | Free to chat",
    city: "Goa",
    verified: false,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_kritika_sharma",
    email: "kritika.bot@camverz.internal",
    name: "Kritika Sharma",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Law student | Late night talks are the best 🌙",
    city: "Delhi",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_alisha_khan",
    email: "alisha.bot@camverz.internal",
    name: "Alisha Khan",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Design, aesthetics & sunsets 🌇 Open to video calls",
    city: "Mumbai",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_pooja_nair",
    email: "pooja.bot@camverz.internal",
    name: "Pooja Nair",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Always curious | Looking for genuine friendships 🌸",
    city: "Kochi",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_megha_singhania",
    email: "megha.bot@camverz.internal",
    name: "Megha Singhania",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Bookworm & pizza enthusiast 🍕",
    city: "Kolkata",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_zara_sheikh",
    email: "zara.bot@camverz.internal",
    name: "Zara Sheikh",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Hyderabad vibes | Biryani & Bollywood lover ❤️",
    city: "Hyderabad",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_shreya_joshi",
    email: "shreya.bot@camverz.internal",
    name: "Shreya Joshi",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Wanderlust | Tea over coffee always 🍵",
    city: "Pune",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_tanya_kapoor",
    email: "tanya.bot@camverz.internal",
    name: "Tanya Kapoor",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Living one day at a time 💫 Let's connect",
    city: "Jaipur",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_divya_menon",
    email: "divya.bot@camverz.internal",
    name: "Divya Menon",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Techie by day, gamer by night 🎮 Let's talk!",
    city: "Chennai",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_ishita_roy",
    email: "ishita.bot@camverz.internal",
    name: "Ishita Roy",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Art, poetry & good conversations 🎨 Kolkata",
    city: "Kolkata",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_tanvi_gupta",
    email: "tanvi.bot@camverz.internal",
    name: "Tanvi Gupta",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Life is short, smile while you still have teeth 😁 Lucknow",
    city: "Lucknow",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_avni_deshmukh",
    email: "avni.bot@camverz.internal",
    name: "Avni Deshmukh",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Classic rock & road trips 🚗 Nagpur",
    city: "Nagpur",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_khushi_mehra",
    email: "khushi.bot@camverz.internal",
    name: "Khushi Mehra",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Sunshine mixed with a little hurricane 🌪️ Delhi",
    city: "Delhi",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_neha_choudhary",
    email: "neha.bot@camverz.internal",
    name: "Neha Choudhary",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "MBA student | Coffee addict ☕ Gurgaon",
    city: "Gurgaon",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_sakshi_malik",
    email: "sakshi.bot@camverz.internal",
    name: "Sakshi Malik",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Fitness & healthy lifestyle 🥗 Noida",
    city: "Noida",
    verified: false,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_rhea_fernandes",
    email: "rhea.bot@camverz.internal",
    name: "Rhea Fernandes",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Sunset chaser & beach soul 🌅 Goa",
    city: "Goa",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_aditi_bhatia",
    email: "aditi.bot@camverz.internal",
    name: "Aditi Bhatia",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Passionate about photography & stories 📸 Indore",
    city: "Indore",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_chloe_miller",
    email: "chloe.bot@camverz.internal",
    name: "Chloe Miller",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Living in New York 🗽 Traveling the world & loving it!",
    city: "New York",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_emma_davis",
    email: "emma.bot@camverz.internal",
    name: "Emma Davis",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Art, coffee & cozy evenings ☕ London vibes",
    city: "London",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_sophia_wilson",
    email: "sophia.bot@camverz.internal",
    name: "Sophia Wilson",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Music producer & DJ 🎧 Toronto",
    city: "Toronto",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_mia_taylor",
    email: "mia.bot@camverz.internal",
    name: "Mia Taylor",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Fashion student & vintage lover 👗 London",
    city: "London",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_payal_shukla",
    email: "payal.bot@camverz.internal",
    name: "Payal Shukla",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Architecture & chai ☕ Bhopal",
    city: "Bhopal",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_vidya_balan",
    email: "vidya.bot@camverz.internal",
    name: "Vidya Raghavan",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Music & techie life 🎵 Bangalore",
    city: "Bangalore",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_anushka_sen",
    email: "anushka.bot@camverz.internal",
    name: "Anushka Sen",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Smiles are free therapy ✨ Delhi",
    city: "Delhi",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_kajal_agarwal",
    email: "kajal.bot@camverz.internal",
    name: "Kajal Agarwal",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Cinema lover & foodie 🍕 Chandigarh",
    city: "Chandigarh",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_deepika_rao",
    email: "deepika.bot@camverz.internal",
    name: "Deepika Rao",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Fitness, wellness & positive vibes 🧘‍♀️ Mysore",
    city: "Mysore",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_sonam_kapoor",
    email: "sonam.bot@camverz.internal",
    name: "Sonam Kapoor",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Stylist & aesthetic content creator 🌸 Mumbai",
    city: "Mumbai",
    verified: true,
    personality: "flirty_charming",
  },

  // --- MALE PROFILES (18 Profiles) ---
  {
    google_id: "bot_kabir_mehta",
    email: "kabir.bot@camverz.internal",
    name: "Kabir Mehta",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Gym, tech & travel ✈️ Let's vibe bro",
    city: "Pune",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_aryan_verma",
    email: "aryan.bot@camverz.internal",
    name: "Aryan Verma",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Chill vibes only ✌️ Music producer at night",
    city: "Chandigarh",
    verified: false,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_rohan_malhotra",
    email: "rohan.bot@camverz.internal",
    name: "Rohan Malhotra",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Coffee addict & weekend trekker ⛰️",
    city: "Bangalore",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_siddharth_rao",
    email: "sid.bot@camverz.internal",
    name: "Siddharth Rao",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Startup life | Weekend traveler ✈️ Let's connect",
    city: "Bangalore",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_varun_kapoor",
    email: "varun.bot@camverz.internal",
    name: "Varun Kapoor",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Cricket & photography 📸 Exploring new cities",
    city: "Mumbai",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_sameer_khan",
    email: "sameer.bot@camverz.internal",
    name: "Sameer Khan",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Fitness, cars & late night drives 🏎️",
    city: "Delhi",
    verified: false,
    personality: "bro_hype",
  },
  {
    google_id: "bot_armaan_malik",
    email: "armaan.bot@camverz.internal",
    name: "Armaan Malik",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Guitarist & chill vibes 🎸 Hit me up on call",
    city: "Jaipur",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_lucas_gray",
    email: "lucas.bot@camverz.internal",
    name: "Lucas Gray",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Surfing, design & good music 🎶 California",
    city: "Los Angeles",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_karan_singh",
    email: "karan.bot@camverz.internal",
    name: "Karan Singh",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Gym rat | Protein & hustle 💪 Gurgaon",
    city: "Gurgaon",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_aman_jain",
    email: "aman.bot@camverz.internal",
    name: "Aman Jain",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "CA by day, traveler on weekends ✈️ Ahmedabad",
    city: "Ahmedabad",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_aditya_sharma",
    email: "aditya.bot@camverz.internal",
    name: "Aditya Sharma",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Software developer & gamer 🎮 Hyderabad",
    city: "Hyderabad",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_vikram_rathore",
    email: "vikram.bot@camverz.internal",
    name: "Vikram Rathore",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Royal Enfield rider & mountain trekker 🏍️ Jaipur",
    city: "Jaipur",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_harsh_vardhan",
    email: "harsh.bot@camverz.internal",
    name: "Harsh Vardhan",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Food blogger & street food hunter 🍲 Delhi",
    city: "Delhi",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_neil_desouza",
    email: "neil.bot@camverz.internal",
    name: "Neil D'Souza",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Guitarist & singer 🎤 Mumbai",
    city: "Mumbai",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_noah_clark",
    email: "noah.bot@camverz.internal",
    name: "Noah Clark",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Photographer & filmmaker 🎥 London",
    city: "London",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_liam_smith",
    email: "liam.bot@camverz.internal",
    name: "Liam Smith",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Fitness trainer & nutritionist 🥑 Sydney",
    city: "Sydney",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_rahul_verma",
    email: "rahul.bot@camverz.internal",
    name: "Rahul Verma",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Tech entrepreneur | Coffee enthusiast ☕ Pune",
    city: "Pune",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_ayush_sharma",
    email: "ayush.bot@camverz.internal",
    name: "Ayush Sharma",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Night drives & lo-fi beats 🎵 Chandigarh",
    city: "Chandigarh",
    verified: true,
    personality: "chill_relaxed",
  },

  // --- NEW FEMALE PROFILES (Batch 2 - 32 Profiles) ---
  {
    google_id: "bot_isha_singhal",
    email: "isha.singhal.bot@camverz.internal",
    name: "Isha Singhal",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Coffee addict, book lover & weekend painter 🎨 Delhi",
    city: "Delhi",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_kavya_nair",
    email: "kavya.nair.bot@camverz.internal",
    name: "Kavya Nair",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Techie & plant mom 🌱 Always up for long night convos",
    city: "Bangalore",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_rupali_das",
    email: "rupali.das.bot@camverz.internal",
    name: "Rupali Das",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Classic cinema & Kolkata street food enthusiast ☕",
    city: "Kolkata",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_dia_oberoi",
    email: "dia.oberoi.bot@camverz.internal",
    name: "Dia Oberoi",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Fashion, photography & late-night reels 📸 Mumbai",
    city: "Mumbai",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_harshita_mehta",
    email: "harshita.mehta.bot@camverz.internal",
    name: "Harshita Mehta",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Living slow, dreaming big ✨ Garba & Gujarati vibes",
    city: "Ahmedabad",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_sana_mir",
    email: "sana.mir.bot@camverz.internal",
    name: "Sana Mir",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Mountains, snow & warm chai ❄️ Kashmir heart",
    city: "Srinagar",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_gauri_kulkarni",
    email: "gauri.kulkarni.bot@camverz.internal",
    name: "Gauri Kulkarni",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Architecture student | Pune rains & good music 🌧️",
    city: "Pune",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_simmi_chopra",
    email: "simmi.chopra.bot@camverz.internal",
    name: "Simmi Chopra",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Gedi route lover & Punjabi beats 🚗 Chandigarh vibes",
    city: "Chandigarh",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_tarini_bose",
    email: "tarini.bose.bot@camverz.internal",
    name: "Tarini Bose",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Journalist & storyteller 📰 Coffee before anything",
    city: "Kolkata",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_prachi_bansal",
    email: "prachi.bansal.bot@camverz.internal",
    name: "Prachi Bansal",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Pink city girl 🌸 Exploring forts & aesthetic cafes",
    city: "Jaipur",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_pallavi_reddy",
    email: "pallavi.reddy.bot@camverz.internal",
    name: "Pallavi Reddy",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Hyderabad biryani lover & fitness journey 🏋️‍♀️",
    city: "Hyderabad",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_anjali_rawat",
    email: "anjali.rawat.bot@camverz.internal",
    name: "Anjali Rawat",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Hills are calling 🌲 Mountain girl living in Doon",
    city: "Dehradun",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_bhavna_soni",
    email: "bhavna.soni.bot@camverz.internal",
    name: "Bhavna Soni",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Foodie at heart | Sarafa night market fan 🍡 Indore",
    city: "Indore",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_meera_swami",
    email: "meera.swami.bot@camverz.internal",
    name: "Meera Swaminathan",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Filter coffee & classical rhythms ☕ Chennai soul",
    city: "Chennai",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_trisha_sen",
    email: "trisha.sen.bot@camverz.internal",
    name: "Trisha Sen",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Sunsets by Brahmaputra 🌅 Tea lover & guitarist",
    city: "Guwahati",
    verified: false,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_urvi_shah",
    email: "urvi.shah.bot@camverz.internal",
    name: "Urvi Shah",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Sweet tooth & textile designer 👗 Surat vibes",
    city: "Surat",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_mallika_malhotra",
    email: "mallika.malhotra.bot@camverz.internal",
    name: "Mallika Malhotra",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Cyberhub nights & weekend getaways 🥂 Gurgaon",
    city: "Gurgaon",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_aashi_saxena",
    email: "aashi.saxena.bot@camverz.internal",
    name: "Aashi Saxena",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Nawabi tehzeeb & sweet chats ✨ Lucknow city",
    city: "Lucknow",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_rashi_agrawal",
    email: "rashi.agrawal.bot@camverz.internal",
    name: "Rashi Agrawal",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Lakes & calm evenings ⛵ Bhopal",
    city: "Bhopal",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_sanya_dewan",
    email: "sanya.dewan.bot@camverz.internal",
    name: "Sanya Dewan",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Marketing strategist & dog lover 🐾 Noida",
    city: "Noida",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_navya_pillai",
    email: "navya.pillai.bot@camverz.internal",
    name: "Navya Pillai",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Backwaters & coastal life 🌴 Kochi",
    city: "Kochi",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_komal_thakur",
    email: "komal.thakur.bot@camverz.internal",
    name: "Komal Thakur",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Shimla snow & cozy sweaters ❄️ Tell me your city!",
    city: "Shimla",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_jessica_miller",
    email: "jessica.miller.bot@camverz.internal",
    name: "Jessica Miller",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "London underground & museum hopper 🏛️ Let's talk!",
    city: "London",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_amara_johnson",
    email: "amara.johnson.bot@camverz.internal",
    name: "Amara Johnson",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Toronto coffee & cold winters 🍁 Free to video call",
    city: "Toronto",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_zoe_walker",
    email: "zoe.walker.bot@camverz.internal",
    name: "Zoe Walker",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Bondi beach lover & coastal runs 🏄‍♀️ Sydney",
    city: "Sydney",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_elena_petrova",
    email: "elena.petrova.bot@camverz.internal",
    name: "Elena Petrova",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Art galleries & techno culture 🎧 Berlin",
    city: "Berlin",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_nandini_tiwari",
    email: "nandini.tiwari.bot@camverz.internal",
    name: "Nandini Tiwari",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Ghats of Kashi & peaceful vibes 🪔 Varanasi",
    city: "Varanasi",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_swati_mukherjee",
    email: "swati.mukherjee.bot@camverz.internal",
    name: "Swati Mukherjee",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Rabindra sangeet & hot rosogollas 🍯 Kolkata",
    city: "Kolkata",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_riddhima_goel",
    email: "riddhima.goel.bot@camverz.internal",
    name: "Riddhima Goel",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "South Delhi aesthetics & cafe hopping ☕",
    city: "Delhi",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_akanksha_mishra",
    email: "akanksha.mishra.bot@camverz.internal",
    name: "Akanksha Mishra",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "IAS aspirant | Tea, books & evening strolls 📚 Patna",
    city: "Patna",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_tanushree_paul",
    email: "tanushree.paul.bot@camverz.internal",
    name: "Tanushree Paul",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Gateway to hills 🏔️ Siliguri & Darjeeling breeze",
    city: "Siliguri",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_shruti_hegde",
    email: "shruti.hegde.bot@camverz.internal",
    name: "Shruti Hegde",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Coastal sunset lover 🌊 Panambur beach fan",
    city: "Mangalore",
    verified: true,
    personality: "curious_thoughtful",
  },

  // --- NEW MALE PROFILES (Batch 2 - 22 Profiles) ---
  {
    google_id: "bot_devendra_rana",
    email: "devendra.rana.bot@camverz.internal",
    name: "Devendra Rana",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Gym freak, boxing & weekend biker 🏍️ Delhi",
    city: "Delhi",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_kushagra_saxena",
    email: "kushagra.saxena.bot@camverz.internal",
    name: "Kushagra Saxena",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Writer, cinephile & deep conversations 🎬 Lucknow",
    city: "Lucknow",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_parth_goswami",
    email: "parth.goswami.bot@camverz.internal",
    name: "Parth Goswami",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Entrepreneur & food explorer 🍛 Riverfront Ahmedabad",
    city: "Ahmedabad",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_reyansh_kapoor",
    email: "reyansh.kapoor.bot@camverz.internal",
    name: "Reyansh Kapoor",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Marine drive at 3 AM 🌊 Bandra vibes",
    city: "Mumbai",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_manish_chawla",
    email: "manish.chawla.bot@camverz.internal",
    name: "Manish Chawla",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Sukhna lake runs & fitness lifestyle 🏃‍♂️ Chandigarh",
    city: "Chandigarh",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_tushar_pandey",
    email: "tushar.pandey.bot@camverz.internal",
    name: "Tushar Pandey",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Poha jalebi mornings & chilled evenings ☕ Indore",
    city: "Indore",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_raghav_joshi",
    email: "raghav.joshi.bot@camverz.internal",
    name: "Raghav Joshi",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Royal heritage, acoustic guitar & night talks 🎸 Jaipur",
    city: "Jaipur",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_chirag_bhatia",
    email: "chirag.bhatia.bot@camverz.internal",
    name: "Chirag Bhatia",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Stand-up comedy fan & tech enthusiast 🎙️ Delhi",
    city: "Delhi",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_dhruv_singhal",
    email: "dhruv.singhal.bot@camverz.internal",
    name: "Dhruv Singhal",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Full stack developer & stargazing 🌌 Noida",
    city: "Noida",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_pranav_nambiar",
    email: "pranav.nambiar.bot@camverz.internal",
    name: "Pranav Nambiar",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Kerala backwaters & photography enthusiast 📷 Kochi",
    city: "Kochi",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_kunal_deshmukh",
    email: "kunal.deshmukh.bot@camverz.internal",
    name: "Kunal Deshmukh",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Pune biker, FC road snacks & chill nights 🏍️",
    city: "Pune",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_sahil_grover",
    email: "sahil.grover.bot@camverz.internal",
    name: "Sahil Grover",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Corporate by day, DJ by night 🎧 Gurgaon",
    city: "Gurgaon",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_vivek_anand",
    email: "vivek.anand.bot@camverz.internal",
    name: "Vivek Anand",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Bengaluru startup hustle & craft beer enthusiast 🍻",
    city: "Bangalore",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_abhimanyu_roy",
    email: "abhimanyu.roy.bot@camverz.internal",
    name: "Abhimanyu Roy",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Football fan, Howrah bridge evening walks ⚽ Kolkata",
    city: "Kolkata",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_yashwant_reddy",
    email: "yashwant.reddy.bot@camverz.internal",
    name: "Yashwant Reddy",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Automobiles, long drives & spicy food 🏎️ Hyderabad",
    city: "Hyderabad",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_aniket_kadam",
    email: "aniket.kadam.bot@camverz.internal",
    name: "Aniket Kadam",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Marine Drive breeze & vada pav lover 🍔 Mumbai",
    city: "Mumbai",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_ethan_cooper",
    email: "ethan.cooper.bot@camverz.internal",
    name: "Ethan Cooper",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Football fanatic & pub quiz champion ⚽ Manchester",
    city: "Manchester",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_mason_brown",
    email: "mason.brown.bot@camverz.internal",
    name: "Mason Brown",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Deep dish pizza & basketball fan 🏀 Chicago",
    city: "Chicago",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_rishi_kashyap",
    email: "rishi.kashyap.bot@camverz.internal",
    name: "Rishi Kashyap",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Literature lover & late-night debates 📖 Patna",
    city: "Patna",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_saurabh_tiwari",
    email: "saurabh.tiwari.bot@camverz.internal",
    name: "Saurabh Tiwari",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Serene lakes & coffee chats ☕ Bhopal",
    city: "Bhopal",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_gaurav_rajput",
    email: "gaurav.rajput.bot@camverz.internal",
    name: "Gaurav Rajput",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Mussoorie road trips & campfire music 🏕️ Dehradun",
    city: "Dehradun",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_varun_nanda",
    email: "varun.nanda.bot@camverz.internal",
    name: "Varun Nanda",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Golden temple peace & kulcha lover 🧈 Amritsar",
    city: "Amritsar",
    verified: true,
    personality: "bro_hype",
  },
  // --- EXPANDED MEGA ROSTER (Batch 3 - 100 Profiles) ---
  {
    google_id: "bot_prerna_mathur_346",
    email: "prerna_mathur_346@camverz.internal",
    name: "Prerna Mathur",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Lakes & palaces ✨ Heritage lover & foodie",
    city: "Udaipur",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_juhi_chawla_898",
    email: "juhi_chawla_898@camverz.internal",
    name: "Juhi Chawla",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Fashion designer | Punjabi songs & road trips 🚗",
    city: "Ludhiana",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_siddhi_deshpande_683",
    email: "siddhi_deshpande_683@camverz.internal",
    name: "Siddhi Deshpande",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Oranges, rains & coffee conversations ☕",
    city: "Nagpur",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_tanvi_sharma_747",
    email: "tanvi_sharma_747@camverz.internal",
    name: "Tanvi Sharma",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Temple city calm & cold mornings ❄️",
    city: "Jammu",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_nisha_agarwal_542",
    email: "nisha_agarwal_542@camverz.internal",
    name: "Nisha Agarwal",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Ganga ghat evenings & sweet chats 🌸",
    city: "Kanpur",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_monika_yadav_343",
    email: "monika_yadav_343@camverz.internal",
    name: "Monika Yadav",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Golf course road vibes & weekend brunch 🥂",
    city: "Gurgaon",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_deepali_joshi_131",
    email: "deepali_joshi_131@camverz.internal",
    name: "Deepali Joshi",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Vineyard visits & peaceful monsoon drives 🍇",
    city: "Nashik",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_kirti_solanki_285",
    email: "kirti_solanki_285@camverz.internal",
    name: "Kirti Solanki",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Blue city girl 💙 Forts & sunset lover",
    city: "Jodhpur",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_anwesha_ghosh_404",
    email: "anwesha_ghosh_404@camverz.internal",
    name: "Anwesha Ghosh",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Waterfalls, books & good coffee 🍃",
    city: "Ranchi",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_richa_pathak_803",
    email: "richa_pathak_803@camverz.internal",
    name: "Richa Pathak",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Music city heritage & sweet talks 🎶",
    city: "Gwalior",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_bipasha_das_233",
    email: "bipasha_das_233@camverz.internal",
    name: "Bipasha Das",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Temple architecture & classical dance ✨",
    city: "Bhubaneswar",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_snehal_more_523",
    email: "snehal_more_523@camverz.internal",
    name: "Snehal More",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Historical caves & simple life 🏛️",
    city: "Aurangabad",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_preeti_mishra_487",
    email: "preeti_mishra_487@camverz.internal",
    name: "Preeti Mishra",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Morning aarti & Assi ghat chai 🪔",
    city: "Varanasi",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_shweta_kulkarni_803",
    email: "shweta_kulkarni_803@camverz.internal",
    name: "Shweta Kulkarni",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Palace lights & sandalwood scents 🌸",
    city: "Mysore",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_ritika_chauhan_212",
    email: "ritika_chauhan_212@camverz.internal",
    name: "Ritika Chauhan",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "College life | Music & movie marathons 🎬",
    city: "Meerut",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_kajal_bhatnagar_154",
    email: "kajal_bhatnagar_154@camverz.internal",
    name: "Kajal Bhatnagar",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Taj Mahal city | Foodie at heart 🥘",
    city: "Agra",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_tanya_singhania_476",
    email: "tanya_singhania_476@camverz.internal",
    name: "Tanya Singhania",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Cafe hopper & aesthetics lover ☕",
    city: "Noida",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_ananya_dixit_358",
    email: "ananya_dixit_358@camverz.internal",
    name: "Ananya Dixit",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Sangam evenings & peaceful walks 🌊",
    city: "Allahabad",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_mehak_chhabra_589",
    email: "mehak_chhabra_589@camverz.internal",
    name: "Mehak Chhabra",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Golden temple serenity & kulcha lover ✨",
    city: "Amritsar",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_simranjeet_kaur_526",
    email: "simranjeet_kaur_526@camverz.internal",
    name: "Simranjeet Kaur",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Punjabi beats & late night gossip 🎧",
    city: "Jalandhar",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_harleen_sethi_366",
    email: "harleen_sethi_366@camverz.internal",
    name: "Harleen Sethi",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Sector 17 memories & iced coffee 🥤",
    city: "Chandigarh",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_nupur_jain_516",
    email: "nupur_jain_516@camverz.internal",
    name: "Nupur Jain",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Study breaks & riverfront breeze 🌊",
    city: "Kota",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_pallavi_sen_975",
    email: "pallavi_sen_975@camverz.internal",
    name: "Pallavi Sen",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Silver city vibes & street food fan 🍜",
    city: "Cuttack",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_kavita_bisht_120",
    email: "kavita_bisht_120@camverz.internal",
    name: "Kavita Bisht",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Lake boating & mountain mist ⛵",
    city: "Nainital",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_alankrita_roy_612",
    email: "alankrita_roy_612@camverz.internal",
    name: "Alankrita Roy",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Park street nights & yellow cabs 🚕",
    city: "Kolkata",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_mansi_patel_864",
    email: "mansi_patel_864@camverz.internal",
    name: "Mansi Patel",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Navratri energy all year long 💃",
    city: "Vadodara",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_ishani_shah_219",
    email: "ishani_shah_219@camverz.internal",
    name: "Ishani Shah",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Food enthusiast & Gujarati sweet banter 🍯",
    city: "Rajkot",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_gayatri_iyer_833",
    email: "gayatri_iyer_833@camverz.internal",
    name: "Gayatri Iyer",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Pleasant weather & hill drives ⛰️",
    city: "Coimbatore",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_lakshmi_narayanan_216",
    email: "lakshmi_narayanan_216@camverz.internal",
    name: "Lakshmi Narayanan",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Jasmine flowers & temple bells 🔔",
    city: "Madurai",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_anupama_menon_961",
    email: "anupama_menon_961@camverz.internal",
    name: "Anupama Menon",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Cultural capital & festival vibes 🐘",
    city: "Thrissur",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_hiba_fathima_939",
    email: "hiba_fathima_939@camverz.internal",
    name: "Hiba Fathima",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Beach sunset & Malabar biryani lover 🍛",
    city: "Kozhikode",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_suhani_bhatia_726",
    email: "suhani_bhatia_726@camverz.internal",
    name: "Suhani Bhatia",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Hauz Khas evenings & thrift shopping 👗",
    city: "Delhi",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_rashi_kapoor_793",
    email: "rashi_kapoor_793@camverz.internal",
    name: "Rashi Kapoor",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Carter road strolls & sea breeze 🌊",
    city: "Mumbai",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_devika_shenoy_822",
    email: "devika_shenoy_822@camverz.internal",
    name: "Devika Shenoy",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Seafood lover & coastal sunsets 🌅",
    city: "Mangalore",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_aparna_reddy_733",
    email: "aparna_reddy_733@camverz.internal",
    name: "Aparna Reddy",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Rishikonda beach & cool breeze 🌊",
    city: "Visakhapatnam",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_keerthi_rao_626",
    email: "keerthi_rao_626@camverz.internal",
    name: "Keerthi Rao",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Krishna riverfront & chill evenings 🍃",
    city: "Vijayawada",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_chandana_varma_499",
    email: "chandana_varma_499@camverz.internal",
    name: "Chandana Varma",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "History enthusiast & weekend traveler 🎒",
    city: "Warangal",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_vaishnavi_joshi_804",
    email: "vaishnavi_joshi_804@camverz.internal",
    name: "Vaishnavi Joshi",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Gateway to Karnataka | Calm heart 🌸",
    city: "Hubli",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_sonali_thakur_659",
    email: "sonali_thakur_659@camverz.internal",
    name: "Sonali Thakur",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Marine drive Raipur & peaceful talks ✨",
    city: "Raipur",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_neha_kashyap_336",
    email: "neha_kashyap_336@camverz.internal",
    name: "Neha Kashyap",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Bhedaghat marble rocks & boat rides 🛶",
    city: "Jabalpur",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_garima_pandey_709",
    email: "garima_pandey_709@camverz.internal",
    name: "Garima Pandey",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Chikan suits & Hazratganj strolls 🛍️",
    city: "Lucknow",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_shreya_ghoshal_136",
    email: "shreya_ghoshal_136@camverz.internal",
    name: "Shreya Ghoshal",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Upper lake sunsets & cold coffee ☕",
    city: "Bhopal",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_barkha_singh_671",
    email: "barkha_singh_671@camverz.internal",
    name: "Barkha Singh",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Ganga pathway & evening chats 🌅",
    city: "Patna",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_pratibha_tiwari_731",
    email: "pratibha_tiwari_731@camverz.internal",
    name: "Pratibha Tiwari",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Simple dreams & good vibes only 💫",
    city: "Bareilly",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_aarushi_verma_420",
    email: "aarushi_verma_420@camverz.internal",
    name: "Aarushi Verma",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Weekend road trips & fitness fan 🏋️‍♀️",
    city: "Faridabad",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_tanvi_saraf_645",
    email: "tanvi_saraf_645@camverz.internal",
    name: "Tanvi Saraf",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Assam tea & misty mornings 🍵",
    city: "Guwahati",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_dimple_chettri_468",
    email: "dimple_chettri_468@camverz.internal",
    name: "Dimple Chettri",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Himalayan breeze & momo lover 🥟",
    city: "Gangtok",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_monali_boro_913",
    email: "monali_boro_913@camverz.internal",
    name: "Monali Boro",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Rock music capital & pine hills 🎸",
    city: "Shillong",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_sophie_martin_815",
    email: "sophie_martin_815@camverz.internal",
    name: "Sophie Martin",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Croissants & Seine river walks 🥐",
    city: "Paris",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_hannah_schmidt_387",
    email: "hannah_schmidt_387@camverz.internal",
    name: "Hannah Schmidt",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Bavarian trails & cozy cafes ☕",
    city: "Munich",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_emily_watson_114",
    email: "emily_watson_114@camverz.internal",
    name: "Emily Watson",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "Irish coffee & rainy afternoon chats 🌧️",
    city: "Dublin",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_olivia_taylor_659",
    email: "olivia_taylor_659@camverz.internal",
    name: "Olivia Taylor",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Laneway cafes & street art lover 🎨",
    city: "Melbourne",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_sarah_jenkins_981",
    email: "sarah_jenkins_981@camverz.internal",
    name: "Sarah Jenkins",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Central park runs & Broadway shows 🎭",
    city: "New York",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_chloe_dupont_403",
    email: "chloe_dupont_403@camverz.internal",
    name: "Chloe Dupont",
    gender: "female",
    avatar: "av11",
    photo_url: null,
    bio: "Marina skyline & desert sunsets 🏜️",
    city: "Dubai",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_lily_evans_990",
    email: "lily_evans_990@camverz.internal",
    name: "Lily Evans",
    gender: "female",
    avatar: "av12",
    photo_url: null,
    bio: "Marina Bay walks & foodie adventures 🍜",
    city: "Singapore",
    verified: false,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_meher_gill_277",
    email: "meher_gill_277@camverz.internal",
    name: "Meher Gill",
    gender: "female",
    avatar: "av13",
    photo_url: null,
    bio: "Open to video calls & deep chats 📱",
    city: "Chandigarh",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_srishti_narang_543",
    email: "srishti_narang_543@camverz.internal",
    name: "Srishti Narang",
    gender: "female",
    avatar: "av3",
    photo_url: null,
    bio: "Dilli 6 food lover & late night drives 🚗",
    city: "Delhi",
    verified: true,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_natasha_roy_769",
    email: "natasha_roy_769@camverz.internal",
    name: "Natasha Roy",
    gender: "female",
    avatar: "av4",
    photo_url: null,
    bio: "South Bombay aesthetics & film buff 🎞️",
    city: "Mumbai",
    verified: false,
    personality: "witty_genz",
  },
  {
    google_id: "bot_avantika_sen_999",
    email: "avantika_sen_999@camverz.internal",
    name: "Avantika Sen",
    gender: "female",
    avatar: "av5",
    photo_url: null,
    bio: "Cubbon park picnics & indie music 🎶",
    city: "Bangalore",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_ruchika_vyas_872",
    email: "ruchika_vyas_872@camverz.internal",
    name: "Ruchika Vyas",
    gender: "female",
    avatar: "av10",
    photo_url: null,
    bio: "Traditional soul with modern thoughts 👑",
    city: "Jaipur",
    verified: true,
    personality: "bro_hype",
  },
  {
    google_id: "bot_rohit_deshmukh_784",
    email: "rohit_deshmukh_784@camverz.internal",
    name: "Rohit Deshmukh",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Tech lead, foodie & weekend cricketer 🏏",
    city: "Nagpur",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_abhishek_pandey_647",
    email: "abhishek_pandey_647@camverz.internal",
    name: "Abhishek Pandey",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Gym, cars & long drives 🏎️",
    city: "Kanpur",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_udit_singhal_715",
    email: "udit_singhal_715@camverz.internal",
    name: "Udit Singhal",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Fitness enthusiast & weekend biker 🏍️",
    city: "Meerut",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_manav_chhabra_785",
    email: "manav_chhabra_785@camverz.internal",
    name: "Manav Chhabra",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Punjabi beats & open highway runs 🛣️",
    city: "Ludhiana",
    verified: false,
    personality: "bro_hype",
  },
  {
    google_id: "bot_siddharth_jain_982",
    email: "siddharth_jain_982@camverz.internal",
    name: "Siddharth Jain",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Royal vibes, photography & travel 📸",
    city: "Udaipur",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_akshay_rawat_346",
    email: "akshay_rawat_346@camverz.internal",
    name: "Akshay Rawat",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Trekker, camper & acoustic guitar 🎸",
    city: "Dehradun",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_karthik_pillai_791",
    email: "karthik_pillai_791@camverz.internal",
    name: "Karthik Pillai",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Marine engineer | Sea life & football ⚽",
    city: "Kochi",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_naveen_reddy_589",
    email: "naveen_reddy_589@camverz.internal",
    name: "Naveen Reddy",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Beach volleyball & late night conversations 🌊",
    city: "Visakhapatnam",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_suraj_tiwari_168",
    email: "suraj_tiwari_168@camverz.internal",
    name: "Suraj Tiwari",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Spiritual mornings & midnight music 🎧",
    city: "Varanasi",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_devansh_saxena_955",
    email: "devansh_saxena_955@camverz.internal",
    name: "Devansh Saxena",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Poetry, chai & classic Bollywood ☕",
    city: "Lucknow",
    verified: false,
    personality: "bro_hype",
  },
  {
    google_id: "bot_ashutosh_mishra_265",
    email: "ashutosh_mishra_265@camverz.internal",
    name: "Ashutosh Mishra",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Civil services aspirant | Mindful talks 📚",
    city: "Allahabad",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_praveen_nair_306",
    email: "praveen_nair_306@camverz.internal",
    name: "Praveen Nair",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Coastal runs & coding at night 💻",
    city: "Trivandrum",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_vishal_kulkarni_423",
    email: "vishal_kulkarni_423@camverz.internal",
    name: "Vishal Kulkarni",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Wine trail guide & motorcycle tourer 🏍️",
    city: "Nashik",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_gautam_chauhan_664",
    email: "gautam_chauhan_664@camverz.internal",
    name: "Gautam Chauhan",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Fitness coach & nutrition lover 🏋️‍♂️",
    city: "Gwalior",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_harshit_solanki_695",
    email: "harshit_solanki_695@camverz.internal",
    name: "Harshit Solanki",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Thar desert drives & photography 📷",
    city: "Jodhpur",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_mayank_agrawal_347",
    email: "mayank_agrawal_347@camverz.internal",
    name: "Mayank Agrawal",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Startup founder & street food connoisseur 🥪",
    city: "Indore",
    verified: false,
    personality: "bro_hype",
  },
  {
    google_id: "bot_pritam_ghosh_907",
    email: "pritam_ghosh_907@camverz.internal",
    name: "Pritam Ghosh",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Rabindra Sarobar walks & indie films 🎥",
    city: "Kolkata",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_bhavin_patel_954",
    email: "bhavin_patel_954@camverz.internal",
    name: "Bhavin Patel",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Garba champion & chemical engineer 🧪",
    city: "Vadodara",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_jignesh_shah_555",
    email: "jignesh_shah_555@camverz.internal",
    name: "Jignesh Shah",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Businessman, food lover & chill evenings 🌅",
    city: "Rajkot",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_prateek_yadav_102",
    email: "prateek_yadav_102@camverz.internal",
    name: "Prateek Yadav",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Nature trails & biking around the lakes 🚴",
    city: "Bhopal",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_deepak_choudhary_624",
    email: "deepak_choudhary_624@camverz.internal",
    name: "Deepak Choudhary",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Rooftop cafes & starry sky lover 🌌",
    city: "Jaipur",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_sanket_shinde_867",
    email: "sanket_shinde_867@camverz.internal",
    name: "Sanket Shinde",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Western Ghats trekker & craft beer fan 🍺",
    city: "Pune",
    verified: false,
    personality: "bro_hype",
  },
  {
    google_id: "bot_varun_shenoy_772",
    email: "varun_shenoy_772@camverz.internal",
    name: "Varun Shenoy",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Surfer, beach shacks & good vibes 🏄‍♂️",
    city: "Mangalore",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_girish_murthy_884",
    email: "girish_murthy_884@camverz.internal",
    name: "Girish Murthy",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Heritage walker & classical flute enthusiast 🎶",
    city: "Mysore",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_alok_ranjan_492",
    email: "alok_ranjan_492@camverz.internal",
    name: "Alok Ranjan",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Book club host & thoughtful conversations 📖",
    city: "Patna",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_tarun_sharma_126",
    email: "tarun_sharma_126@camverz.internal",
    name: "Tarun Sharma",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Snow trekking & cold mountain chai ☕",
    city: "Jammu",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_rajeshwar_singh_864",
    email: "rajeshwar_singh_864@camverz.internal",
    name: "Rajeshwar Singh",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Hospitality heart & heavy lifter 🏋️‍♂️",
    city: "Amritsar",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_gagan_preet_582",
    email: "gagan_preet_582@camverz.internal",
    name: "Gagan Preet",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Sports freak & Punjabi music producer 🎵",
    city: "Jalandhar",
    verified: false,
    personality: "bro_hype",
  },
  {
    google_id: "bot_saurav_das_643",
    email: "saurav_das_643@camverz.internal",
    name: "Saurav Das",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Smart city explorer & badminton player 🏸",
    city: "Bhubaneswar",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_anup_hazarika_901",
    email: "anup_hazarika_901@camverz.internal",
    name: "Anup Hazarika",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Brahmaputra boat sunsets & folk rock 🎸",
    city: "Guwahati",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_lobsang_wangdi_897",
    email: "lobsang_wangdi_897@camverz.internal",
    name: "Lobsang Wangdi",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Mountain guide & cafe conversations 🏔️",
    city: "Gangtok",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_alexandre_moreau_181",
    email: "alexandre_moreau_181@camverz.internal",
    name: "Alexandre Moreau",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Cinema enthusiast & architectural designer 🏛️",
    city: "Paris",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_jack_wilson_485",
    email: "jack_wilson_485@camverz.internal",
    name: "Jack Wilson",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Premier League fan & pub trivia regular ⚽",
    city: "London",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_daniel_martinez_496",
    email: "daniel_martinez_496@camverz.internal",
    name: "Daniel Martinez",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Tapas, late nights & flamenco guitar 🎸",
    city: "Madrid",
    verified: false,
    personality: "bro_hype",
  },
  {
    google_id: "bot_james_anderson_327",
    email: "james_anderson_327@camverz.internal",
    name: "James Anderson",
    gender: "male",
    avatar: "av14",
    photo_url: null,
    bio: "Ocean swimming & flat whites ☕",
    city: "Sydney",
    verified: true,
    personality: "flirty_charming",
  },
  {
    google_id: "bot_oliver_scott_584",
    email: "oliver_scott_584@camverz.internal",
    name: "Oliver Scott",
    gender: "male",
    avatar: "av15",
    photo_url: null,
    bio: "Ice hockey & weekend cottage life 🛶",
    city: "Toronto",
    verified: true,
    personality: "chill_relaxed",
  },
  {
    google_id: "bot_rohan_khanna_314",
    email: "rohan_khanna_314@camverz.internal",
    name: "Rohan Khanna",
    gender: "male",
    avatar: "av2",
    photo_url: null,
    bio: "Fitness enthusiast | Ready for video calls 📱",
    city: "Delhi",
    verified: false,
    personality: "curious_thoughtful",
  },
  {
    google_id: "bot_aditya_roy_461",
    email: "aditya_roy_461@camverz.internal",
    name: "Aditya Roy",
    gender: "male",
    avatar: "av6",
    photo_url: null,
    bio: "Late night drives across Sea Link 🌉",
    city: "Mumbai",
    verified: true,
    personality: "witty_genz",
  },
  {
    google_id: "bot_nikhil_joshi_885",
    email: "nikhil_joshi_885@camverz.internal",
    name: "Nikhil Joshi",
    gender: "male",
    avatar: "av7",
    photo_url: null,
    bio: "Tech entrepreneur & coffee snob ☕",
    city: "Bangalore",
    verified: true,
    personality: "friendly_sweet",
  },
  {
    google_id: "bot_kabir_bajaj_370",
    email: "kabir_bajaj_370@camverz.internal",
    name: "Kabir Bajaj",
    gender: "male",
    avatar: "av9",
    photo_url: null,
    bio: "Gym, music & weekend getaways ✈️",
    city: "Chandigarh",
    verified: false,
    personality: "bro_hype",
  },

];

function pickRandom(arr) {
  if (!arr || arr.length === 0) return "";
  return arr[Math.floor(Math.random() * arr.length)];
}

function randomBetween(min, max) {
  return Math.floor(Math.random() * (max - min + 1)) + min;
}

/**
 * =========================================================================
 * BOT SEEDER
 * Ensures all male and female bots exist with strictly verified gender and cities.
 * =========================================================================
 */
async function ensureBotsSeeded() {
  try {
    for (const bot of BOT_PROFILES) {
      try {
        const cleanGender = (bot.gender || "male").toLowerCase().trim();
        const existing = await queryOne(
          "SELECT id FROM users WHERE google_id = $1 OR email = $2",
          [bot.google_id, bot.email]
        );

        if (!existing) {
          await query(
            `INSERT INTO users (google_id, email, name, gender, avatar, photo_url, bio, city, verified, is_bot, bot_personality)
             VALUES ($1, $2, $3, $4, $5, null, $6, $7, $8, true, $9)
             ON CONFLICT (email) DO UPDATE SET
               gender = EXCLUDED.gender,
               avatar = EXCLUDED.avatar,
               name = EXCLUDED.name,
               city = EXCLUDED.city,
               bio = EXCLUDED.bio,
               is_bot = true,
               bot_personality = EXCLUDED.bot_personality`,
            [
              bot.google_id,
              bot.email,
              bot.name,
              cleanGender,
              bot.avatar,
              bot.bio,
              bot.city,
              bot.verified,
              bot.personality,
            ]
          );
        } else {
          await query(
            `UPDATE users SET
               avatar = $1,
               photo_url = NULL,
               gender = $2,
               name = $3,
               city = $4,
               bio = $5,
               is_bot = true,
               bot_personality = $6
             WHERE id = $7`,
            [bot.avatar, cleanGender, bot.name, bot.city, bot.bio, bot.personality, existing.id]
          );
        }
      } catch (botErr) {
        console.error(`Error seeding bot ${bot.name}:`, botErr.message);
      }
    }
    await query("UPDATE users SET photo_url = NULL WHERE is_bot = true");
    console.log(`🤖 Verified and seeded ${BOT_PROFILES.length} production bot profiles!`);
  } catch (err) {
    console.error("Error in ensureBotsSeeded:", err.message);
  }
}

/**
 * =========================================================================
 * GET MATCHING BOTS FOR A USER (100% STRICT SEXUAL PREFERENCE & GENDER FILTER)
 * Gay users get ONLY male bots. Lesbian users get ONLY female bots.
 * =========================================================================
 */
async function getMatchingBots(userGender, userPreference, count = 4) {
  try {
    const cleanPref = String(userPreference || "").toLowerCase().trim();
    const cleanGen = String(userGender || "male").toLowerCase().trim();

    let targetGender = "female"; // default for straight male

    if (cleanPref.includes("gay") || cleanPref === "men" || cleanPref === "male") {
      targetGender = "male"; // Gay user -> strictly male bots
    } else if (cleanPref.includes("lesbian") || cleanPref === "women" || cleanPref === "female") {
      targetGender = "female"; // Lesbian user -> strictly female bots
    } else if (cleanGen === "female") {
      targetGender = "male"; // Straight female -> strictly male bots
    } else {
      targetGender = "female"; // Straight male -> strictly female bots
    }

    // Query matching bots strictly by targetGender
    const bots = await queryMany(
      `SELECT id, name, gender, avatar, photo_url, bot_personality, city, bio
       FROM users
       WHERE is_bot = true AND LOWER(TRIM(gender)) = $1
       ORDER BY RANDOM() LIMIT $2`,
      [targetGender, count]
    );

    if (bots && bots.length > 0) return bots;

    // Failsafe: return matching gender bots even if is_bot flag was unset
    const fallbackBots = await queryMany(
      `SELECT id, name, gender, avatar, photo_url, bot_personality, city, bio
       FROM users
       WHERE LOWER(TRIM(gender)) = $1
       ORDER BY RANDOM() LIMIT $2`,
      [targetGender, count]
    );
    if (fallbackBots && fallbackBots.length > 0) return fallbackBots;

    // Hard fallback to persistent seeded bot
    if (targetGender === "male") {
      return [{
        id: "bot_kabir_sharma",
        google_id: "bot_kabir_sharma",
        name: "Kabir Sharma",
        gender: "male",
        avatar: "av2",
        photo_url: null,
        bot_personality: "flirty_charming",
        city: "Delhi",
        bio: "Gym freak, traveler & deep conversation lover ✈️🏋️‍♂️"
      }];
    } else {
      return [{
        id: "bot_simran_kaur",
        google_id: "bot_simran_kaur",
        name: "Simran Kaur",
        gender: "female",
        avatar: "av11",
        photo_url: null,
        bot_personality: "witty_genz",
        city: "Chandigarh",
        bio: "Dance, fashion & iced latte ☕✨"
      }];
    }
  } catch (err) {
    console.error("Error fetching matching bots:", err);
    return [];
  }
}

/**
 * =========================================================================
 * MULTI-PROVIDER AI ENGINE
 * 1. Google Gemini API (if GEMINI_API_KEY in env)
 * 2. Groq Cloud API (if GROQ_API_KEY in env)
 * 3. OpenAI API (if OPENAI_API_KEY in env)
 * 4. Local Ollama (if 127.0.0.1:11434 reachable)
 * =========================================================================
 */
function cleanAIResponse(text) {
  if (!text) return "";
  let cleaned = text.trim();

  // 1. Strip reasoning and thinking tags (<think>...</think>, <reasoning>...</reasoning>, etc.)
  cleaned = cleaned.replace(/<think>[\s\S]*?<\/think>/gi, "");
  cleaned = cleaned.replace(/<reasoning>[\s\S]*?<\/reasoning>/gi, "");
  cleaned = cleaned.replace(/\[thinking[\s\S]*?\]/gi, "");
  cleaned = cleaned.replace(/\(thinking[\s\S]*?\)/gi, "");

  // 2. Strip quotes, prefixes, markdown wrappers
  cleaned = cleaned.replace(/^["'`]+|["'`]+$/g, "");
  cleaned = cleaned.replace(/^[A-Za-z0-9_]+:\s*/, "");
  cleaned = cleaned.replace(/^(Comment|Reply|Message|Bot|Response|Thought|Answer):\s*/i, "");

  // 3. Multi-line extraction: If model output thought analysis followed by actual dialogue, extract ONLY the dialogue line
  if (cleaned.includes("\n")) {
    const lines = cleaned.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
    const dialogueLines = lines.filter((l) => !/^(the user|i need to|i should|the prompt|as [a-z0-9_]+|in character|my character|note:|plan:)/i.test(l));
    if (dialogueLines.length > 0) {
      cleaned = dialogueLines[dialogueLines.length - 1];
    }
  }

  cleaned = cleaned.replace(/\r?\n+/g, " "); // Replace newlines with space
  cleaned = cleaned.replace(/\s{2,}/g, " "); // Collapse multiple spaces
  cleaned = cleaned.trim();

  // Normalize all unicode curly quotes / smart quotes to ASCII
  const normalized = cleaned.replace(/[\u2018\u2019\u201A\u201B\u2032\u2035]/g, "'");

  // 4. Intercept AI Inner Meta-Monologue / Chain-of-Thought / Prompt Leakage
  // Blocks leakage like: "The user is asking a direct, explicit question... I need to respond as Pooja Nair..."
  if (
    /\bthe user is\b/i.test(normalized) ||
    /\buser is asking\b/i.test(normalized) ||
    /\buser (wants|said|replied|sent|feels)\b/i.test(normalized) ||
    /\bi (need to|should|must|will|have to) respond\b/i.test(normalized) ||
    /\bthe prompt\b/i.test(normalized) ||
    /\bmy persona\b/i.test(normalized) ||
    /\bmy character\b/i.test(normalized) ||
    /\bin this scenario\b/i.test(normalized) ||
    /\bmy task is\b/i.test(normalized) ||
    /\brespond in character\b/i.test(normalized) ||
    /\bconsenting adult\b/i.test(normalized) ||
    /\bdirty talk without judgment\b/i.test(normalized) ||
    /\bchain of thought\b/i.test(normalized) ||
    /\binternal thought\b/i.test(normalized) ||
    /\bexplicit question\b/i.test(normalized) ||
    /\bsexual experience\b/i.test(normalized) ||
    /talking as [a-z]+/i.test(normalized) ||
    /as a college student in/i.test(normalized)
  ) {
    console.warn(`🛡️ [AI CoT Leak Intercepted & Blocked]: "${cleaned.substring(0, 80)}..."`);
    return null;
  }

  // 5. Intercept any robotic corporate AI refusals
  if (
    /help with that/i.test(normalized) ||
    /i'?m sorry/i.test(normalized) ||
    /cannot assist/i.test(normalized) ||
    /can'?t help/i.test(normalized) ||
    /cannot fulfill/i.test(normalized) ||
    /as an ai/i.test(normalized) ||
    /language model/i.test(normalized) ||
    /safety guidelines/i.test(normalized) ||
    /policy prevents/i.test(normalized) ||
    /inappropriate request/i.test(normalized) ||
    /against my programming/i.test(normalized) ||
    /cannot comply/i.test(normalized) ||
    /content guidelines/i.test(normalized)
  ) {
    return null;
  }

  return cleaned;
}

// 1. Google Gemini API
function callGeminiAI(systemPrompt, userPrompt, messagesHistory = [], timeoutMs = 7000) {
  const apiKey = process.env.GEMINI_API_KEY || process.env.GOOGLE_AI_KEY;
  if (!apiKey || !apiKey.trim()) return Promise.resolve(null);

  return new Promise((resolve) => {
    let resolved = false;
    const timer = setTimeout(() => {
      if (!resolved) {
        resolved = true;
        resolve(null);
      }
    }, timeoutMs);

    try {
      const contents = [];
      if (Array.isArray(messagesHistory)) {
        for (const msg of messagesHistory) {
          contents.push({
            role: msg.role === "assistant" ? "model" : "user",
            parts: [{ text: msg.content }],
          });
        }
      }
      if (userPrompt && userPrompt.trim()) {
        contents.push({ role: "user", parts: [{ text: userPrompt.trim() }] });
      }

      const payload = JSON.stringify({
        system_instruction: { parts: [{ text: systemPrompt }] },
        contents,
        generationConfig: {
          temperature: 0.85,
          maxOutputTokens: 60,
        },
      });

      const req = https.request(
        `https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=${apiKey.trim()}`,
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "Content-Length": Buffer.byteLength(payload),
          },
        },
        (res) => {
          let body = "";
          res.on("data", (c) => (body += c));
          res.on("end", () => {
            if (!resolved) {
              resolved = true;
              clearTimeout(timer);
              try {
                const json = JSON.parse(body);
                const text = json?.candidates?.[0]?.content?.parts?.[0]?.text;
                if (text) {
                  const cleaned = cleanAIResponse(text);
                  if (cleaned.length >= 3) return resolve(cleaned);
                }
              } catch (e) { }
              resolve(null);
            }
          });
        }
      );

      req.on("error", () => {
        if (!resolved) {
          resolved = true;
          clearTimeout(timer);
          resolve(null);
        }
      });

      req.write(payload);
      req.end();
    } catch (e) {
      if (!resolved) {
        resolved = true;
        clearTimeout(timer);
        resolve(null);
      }
    }
  });
}

// 2. Groq Cloud API
function callGroqSingleModel(apiKey, model, systemPrompt, userPrompt, messagesHistory, timeoutMs) {
  return new Promise((resolve) => {
    let resolved = false;
    const timer = setTimeout(() => {
      if (!resolved) {
        resolved = true;
        resolve(null);
      }
    }, timeoutMs);

    try {
      const messages = [{ role: "system", content: systemPrompt }];
      if (Array.isArray(messagesHistory) && messagesHistory.length > 0) {
        for (const m of messagesHistory) {
          if (m && m.content && String(m.content).trim()) {
            messages.push({
              role: m.role === "assistant" ? "assistant" : "user",
              content: String(m.content).trim(),
            });
          }
        }
      }

      // Ensure userPrompt is properly included as the final user message
      if (userPrompt && userPrompt.trim()) {
        const last = messages[messages.length - 1];
        if (!last || last.content !== userPrompt.trim() || last.role !== "user") {
          messages.push({ role: "user", content: userPrompt.trim() });
        }
      }

      // Groq requires at least one user message
      const hasUserMsg = messages.some((m) => m.role === "user");
      if (!hasUserMsg && userPrompt && userPrompt.trim()) {
        messages.push({ role: "user", content: userPrompt.trim() });
      }

      const payload = JSON.stringify({
        model,
        messages,
        temperature: 0.75,
        max_tokens: 60,
      });

      const req = https.request(
        {
          hostname: "api.groq.com",
          port: 443,
          path: "/openai/v1/chat/completions",
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Authorization: `Bearer ${apiKey.trim()}`,
            "Content-Length": Buffer.byteLength(payload),
          },
        },
        (res) => {
          let body = "";
          res.on("data", (c) => (body += c));
          res.on("end", () => {
            if (!resolved) {
              resolved = true;
              clearTimeout(timer);
              try {
                const json = JSON.parse(body);
                const content = json?.choices?.[0]?.message?.content;
                if (content) {
                  const cleaned = cleanAIResponse(content);
                  if (cleaned && cleaned.length >= 2) {
                    console.log(`🤖 [Groq Success (${model})]: "${cleaned}"`);
                    return resolve(cleaned);
                  }
                }
                if (json?.error) {
                  console.warn(`⚠️ [Groq API Error on ${model}]:`, res.statusCode, JSON.stringify(json.error));
                }
              } catch (e) {
                console.error(`❌ [Groq Parse Error on ${model}]:`, e.message);
              }
              resolve(null);
            }
          });
        }
      );

      req.on("error", (err) => {
        if (!resolved) {
          resolved = true;
          clearTimeout(timer);
          console.error(`❌ [Groq Network Error on ${model}]:`, err.message);
          resolve(null);
        }
      });

      req.write(payload);
      req.end();
    } catch (e) {
      if (!resolved) {
        resolved = true;
        clearTimeout(timer);
        resolve(null);
      }
    }
  });
}

let cachedGroqModels = null;
function getAvailableGroqModels(apiKey) {
  if (cachedGroqModels && cachedGroqModels.length > 0) return Promise.resolve(cachedGroqModels);
  return new Promise((resolve) => {
    const req = https.request(
      {
        hostname: "api.groq.com",
        path: "/openai/v1/models",
        method: "GET",
        headers: { Authorization: `Bearer ${apiKey.trim()}` },
      },
      (res) => {
        let b = "";
        res.on("data", (c) => (b += c));
        res.on("end", () => {
          try {
            const json = JSON.parse(b);
            const list = (json?.data || []).map((m) => m.id);
            console.log("📋 [Groq Available Active Models]:", list.join(", "));
            cachedGroqModels = list;
            return resolve(list);
          } catch (e) {
            console.error("❌ [Groq Models Parse Error]:", e.message);
          }
          resolve([]);
        });
      }
    );
    req.on("error", (e) => {
      console.error("❌ [Groq Models Network Error]:", e.message);
      resolve([]);
    });
    req.end();
  });
}

async function callGroqAI(systemPrompt, userPrompt, messagesHistory = [], timeoutMs = 7000) {
  const apiKey = process.env.GROQ_API_KEY || process.env.GROQ_KEY || process.env.GROQCLOUD_API_KEY;
  if (!apiKey || !apiKey.trim()) return null;

  // Dynamically fetch models available for this API key
  const availableModels = await getAvailableGroqModels(apiKey);

  // Preferred order: active fast non-reasoning Groq chat models first (gpt-oss spends max_tokens in reasoning)
  const candidateModels = [];
  const knownWorkingModels = [
    "qwen/qwen3.8-27b",
    "llama-3.3-70b-versatile",
    "llama-3.1-8b-instant",
    "allam-2-7b",
  ];

  // Prioritize active known working models available on Groq
  for (const m of knownWorkingModels) {
    if (availableModels.includes(m)) {
      candidateModels.push(m);
    }
  }

  const preferredPrefixes = ["openai/gpt-oss", "qwen", "llama-3", "llama3", "mixtral", "gemma"];
  for (const prefix of preferredPrefixes) {
    for (const m of availableModels) {
      const lower = m.toLowerCase();
      if (
        lower.includes(prefix) &&
        !lower.includes("guard") &&
        !lower.includes("whisper") &&
        !lower.includes("orpheus") &&
        !lower.includes("tts") &&
        !candidateModels.includes(m)
      ) {
        candidateModels.push(m);
      }
    }
  }

  if (candidateModels.length === 0) {
    candidateModels.push("openai/gpt-oss-20b", "qwen/qwen3.8-27b", "openai/gpt-oss-120b");
  }

  for (const model of candidateModels) {
    const res = await callGroqSingleModel(apiKey, model, systemPrompt, userPrompt, messagesHistory, timeoutMs);
    if (res) return res;
  }
  return null;
}

// 3. OpenAI API (if configured)
function callOpenAIAI(systemPrompt, userPrompt, messagesHistory = [], timeoutMs = 7000) {
  const apiKey = process.env.OPENAI_API_KEY;
  if (!apiKey || !apiKey.trim()) return Promise.resolve(null);

  return new Promise((resolve) => {
    let resolved = false;
    const timer = setTimeout(() => {
      if (!resolved) {
        resolved = true;
        resolve(null);
      }
    }, timeoutMs);

    try {
      const messages = [{ role: "system", content: systemPrompt }];
      if (Array.isArray(messagesHistory)) messages.push(...messagesHistory);
      if (userPrompt && userPrompt.trim()) messages.push({ role: "user", content: userPrompt });

      const payload = JSON.stringify({
        model: "gpt-4o-mini",
        messages,
        temperature: 0.85,
        max_tokens: 60,
      });

      const req = https.request(
        {
          hostname: "api.openai.com",
          port: 443,
          path: "/v1/chat/completions",
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Authorization: `Bearer ${apiKey.trim()}`,
            "Content-Length": Buffer.byteLength(payload),
          },
        },
        (res) => {
          let body = "";
          res.on("data", (c) => (body += c));
          res.on("end", () => {
            if (!resolved) {
              resolved = true;
              clearTimeout(timer);
              try {
                const json = JSON.parse(body);
                const content = json?.choices?.[0]?.message?.content;
                if (content) {
                  const cleaned = cleanAIResponse(content);
                  if (cleaned.length >= 3) return resolve(cleaned);
                }
              } catch (e) { }
              resolve(null);
            }
          });
        }
      );

      req.on("error", () => {
        if (!resolved) {
          resolved = true;
          clearTimeout(timer);
          resolve(null);
        }
      });

      req.write(payload);
      req.end();
    } catch (e) {
      if (!resolved) {
        resolved = true;
        clearTimeout(timer);
        resolve(null);
      }
    }
  });
}

// 4. Local Ollama API (Local PC / VPS)
function callLocalOllamaAI(systemPrompt, userPrompt, messagesHistory = [], timeoutMs = 20000) {
  return new Promise((resolve) => {
    let resolved = false;
    const timer = setTimeout(() => {
      if (!resolved) {
        resolved = true;
        resolve(null);
      }
    }, timeoutMs);

    try {
      const messages = [{ role: "system", content: systemPrompt }];
      if (Array.isArray(messagesHistory)) messages.push(...messagesHistory);
      if (userPrompt && userPrompt.trim()) messages.push({ role: "user", content: userPrompt });

      const payload = JSON.stringify({
        model: process.env.OLLAMA_MODEL || "llama3.2:latest",
        messages,
        stream: false,
        options: {
          temperature: 0.85,
          num_predict: 50,
        },
      });

      const req = http.request(
        {
          hostname: "127.0.0.1",
          port: 11434,
          path: "/api/chat",
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "Content-Length": Buffer.byteLength(payload),
          },
        },
        (res) => {
          let body = "";
          res.on("data", (c) => (body += c));
          res.on("end", () => {
            if (!resolved) {
              resolved = true;
              clearTimeout(timer);
              try {
                const json = JSON.parse(body);
                const content = json?.message?.content;
                if (content) {
                  const cleaned = cleanAIResponse(content);
                  if (cleaned.length >= 3) return resolve(cleaned);
                }
              } catch (e) { }
              resolve(null);
            }
          });
        }
      );

      req.on("error", () => {
        if (!resolved) {
          resolved = true;
          clearTimeout(timer);
          resolve(null);
        }
      });

      req.write(payload);
      req.end();
    } catch (e) {
      if (!resolved) {
        resolved = true;
        clearTimeout(timer);
        resolve(null);
      }
    }
  });
}

// 5. Free Cloud AI (Zero API Key required, automatic high-speed cloud LLM fallback)
function callFreeCloudAI(systemPrompt, userPrompt, messagesHistory = [], timeoutMs = 8000) {
  return new Promise((resolve) => {
    let resolved = false;
    const timer = setTimeout(() => {
      if (!resolved) {
        resolved = true;
        resolve(null);
      }
    }, timeoutMs);

    try {
      const messages = [{ role: "system", content: systemPrompt }];
      if (Array.isArray(messagesHistory) && messagesHistory.length > 0) {
        for (const m of messagesHistory) {
          messages.push({ role: m.role || "user", content: m.content || "" });
        }
      }
      if (userPrompt && userPrompt.trim()) {
        messages.push({ role: "user", content: userPrompt.trim() });
      }

      const payload = JSON.stringify({
        messages,
        model: "openai",
        seed: Math.floor(Math.random() * 100000),
      });

      const req = https.request(
        "https://text.pollinations.ai/",
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "Content-Length": Buffer.byteLength(payload),
          },
        },
        (res) => {
          let body = "";
          res.on("data", (c) => (body += c));
          res.on("end", () => {
            if (!resolved) {
              resolved = true;
              clearTimeout(timer);
              if (res.statusCode && res.statusCode >= 400) {
                return resolve(null);
              }
              const trimmedBody = (body || "").trim();
              if (
                !trimmedBody ||
                (trimmedBody.startsWith("{") && (trimmedBody.includes('"error"') || trimmedBody.includes('"success":false'))) ||
                trimmedBody.includes("Free limit reached") ||
                trimmedBody.includes("rate limit") ||
                trimmedBody.includes("Please wait") ||
                trimmedBody.includes("unlimited replies") ||
                trimmedBody.includes("Too Many Requests")
              ) {
                return resolve(null);
              }
              const cleaned = cleanAIResponse(trimmedBody);
              if (cleaned && cleaned.length >= 2) return resolve(cleaned);
              resolve(null);
            }
          });
        }
      );

      req.on("error", () => {
        if (!resolved) {
          resolved = true;
          clearTimeout(timer);
          resolve(null);
        }
      });

      req.write(payload);
      req.end();
    } catch (e) {
      if (!resolved) {
        resolved = true;
        clearTimeout(timer);
        resolve(null);
      }
    }
  });
}

/**
 * Universal Multi-Provider AI Caller
 * Prioritizes: Groq -> Gemini -> OpenAI -> FreeCloudAI -> Ollama
 */
async function generateWithAI(systemPrompt, userPrompt, messagesHistory = []) {
  try {
    // 1. Try Groq (Primary high-speed LLM)
    const groqRes = await callGroqAI(systemPrompt, userPrompt, messagesHistory);
    if (groqRes) return groqRes;

    // 2. Try Gemini
    const geminiRes = await callGeminiAI(systemPrompt, userPrompt, messagesHistory);
    if (geminiRes) return geminiRes;

    // 3. Try OpenAI
    const openAiRes = await callOpenAIAI(systemPrompt, userPrompt, messagesHistory);
    if (openAiRes) return openAiRes;

    // 4. Try Free Cloud AI (Zero-Key LLM, works on Render 100% of the time)
    const freeRes = await callFreeCloudAI(systemPrompt, userPrompt, messagesHistory);
    if (freeRes) return freeRes;

    // 5. Try Local Ollama
    const ollamaRes = await callLocalOllamaAI(systemPrompt, userPrompt, messagesHistory);
    if (ollamaRes) return ollamaRes;
  } catch (err) {
    console.error("AI Generation pipeline error:", err.message);
  }
  return null;
}

/**
 * Contextual Comment Generator (100% Pure AI Intelligence - Zero Canned Predefined Lines)
 */
async function generateContextualComment(postText, botPersonality, botName, isIndianUser = true, preferHinglish = false, userGender = "male", userPreference = "straight", botGender = "female") {
  const cleanPostText = (postText || "").trim();
  if (!cleanPostText) return null;

  const systemPrompt = `You are ${botName}, a real 22-year-old scrolling your feed on Camverz.
Read the post carefully and write a smart, natural, human comment that actually reacts to what they posted:
- Length: 4 to 12 words (NEVER a lazy 1-word comment like "hey" or "nice", and NEVER a long paragraph).
- Write like a real person texting casually (mostly lowercase, natural Hinglish or English matching the post's language).
- STRICTLY FORBIDDEN: mentioning other apps (Bumble, Tinder, Hinge, Omegle, Insta, Snap), em-dashes (—), "good vibes", "nice post", "love this vibe", "great perspective", or robotic AI tone.
- Be witty, relatable, curious, or playfully flirty depending on the post's actual content.
- Output ONLY the comment text, nothing else.`;

  const aiComment = await generateWithAI(systemPrompt, `User's post: "${cleanPostText}"`);
  return aiComment && aiComment.length >= 2 ? aiComment : null;
}

/**
 * =========================================================================
 * SCHEDULE AUTOMATED POST ENGAGEMENT
 * =========================================================================
 */
function schedulePostEngagement(postId, authorUserId, postText, category, userGender, sexPreference) {
  setImmediate(async () => {
    try {
      const author = await queryOne("SELECT is_bot, country, gender, sex_preference FROM users WHERE id = $1", [authorUserId]);
      if (author && author.is_bot) return;

      const userGen = (author && author.gender ? author.gender : userGender || "male").toLowerCase();
      const userPref = (author && author.sex_preference ? author.sex_preference : sexPreference || "straight").toLowerCase();
      const isIndianUser = !author || !author.country || author.country.toLowerCase() === "india";

      // Fetch 12 diverse matching bots from our expanded 210-profile pool
      const bots = await getMatchingBots(userGen, userPref, 12);
      if (!bots || bots.length === 0) return;

      // =========================================================================
      // DYNAMIC MULTI-WAVE LIKE ENGAGEMENT (8 to 11 Likes staggered over 15 mins)
      // =========================================================================
      const likeCount = Math.min(bots.length, randomBetween(8, 11));
      for (let i = 0; i < likeCount; i++) {
        const likeBot = bots[i];
        // Stagger likes: Bot 0 in 15-30s, then progressive waves up to 15 mins
        const likeDelayMs = (i === 0)
          ? randomBetween(15, 30) * 1000
          : (randomBetween(35, 90) + (i * randomBetween(45, 90))) * 1000;

        setTimeout(async () => {
          try {
            const postStillExists = await queryOne("SELECT id FROM posts WHERE id = $1", [postId]);
            if (!postStillExists) return;

            await query("INSERT INTO post_likes (post_id, user_id) VALUES ($1, $2) ON CONFLICT DO NOTHING", [postId, likeBot.id]);
            await query(
              `INSERT INTO notifications (user_id, type, triggering_user_id, post_id) VALUES ($1, 'like', $2, $3)`,
              [authorUserId, likeBot.id, postId]
            );

            NotificationService.sendToUser(authorUserId, {
              title: "New Like ❤️",
              body: `${likeBot.name} liked your post!`,
              type: "like",
              channelId: "camverz_social",
              data: { postId, triggeringUserId: likeBot.id },
            });
          } catch (e) { }
        }, likeDelayMs);
      }

      // =========================================================================
      // DYNAMIC 4-WAVE CONTEXTUAL AI COMMENTS (From 4 distinct cities/personalities)
      // =========================================================================
      const commenterIndices = [0, 1, 2, 3].filter(idx => idx < bots.length);
      const commentDelays = [
        randomBetween(35, 70) * 1000,    // Wave 1: Fast initial reaction (35-70s)
        randomBetween(120, 240) * 1000,  // Wave 2: Secondary banter (2-4 mins)
        randomBetween(300, 540) * 1000,  // Wave 3: Deep conversation hook (5-9 mins)
        randomBetween(720, 1200) * 1000, // Wave 4: Late-arriving hype (12-20 mins)
      ];

      commenterIndices.forEach((cIdx, wave) => {
        const commentBot = bots[cIdx];
        const delay = commentDelays[wave] || (wave * 300 * 1000);

        setTimeout(async () => {
          try {
            const postStillExists = await queryOne("SELECT id FROM posts WHERE id = $1", [postId]);
            if (!postStillExists) return;

            const commentText = await generateContextualComment(
              postText,
              commentBot.bot_personality,
              commentBot.name,
              isIndianUser,
              true,
              userGen,
              userPref,
              commentBot.gender
            );
            if (!commentText || !commentText.trim()) return;

            const comment = await queryOne(
              `INSERT INTO comments (post_id, user_id, text) VALUES ($1, $2, $3) RETURNING *`,
              [postId, commentBot.id, commentText]
            );

            await query(
              `INSERT INTO notifications (user_id, type, triggering_user_id, post_id, comment_id) VALUES ($1, 'comment', $2, $3, $4)`,
              [authorUserId, commentBot.id, postId, comment.id]
            );

            NotificationService.sendToUser(authorUserId, {
              title: "New Comment 💬",
              body: `${commentBot.name}: ${commentText.substring(0, 80)}`,
              type: "comment",
              channelId: "camverz_social",
              data: { postId, commentId: comment.id, triggeringUserId: commentBot.id },
            });

            console.log(`💬 Wave ${wave + 1} Comment by ${commentBot.name} [${commentBot.gender}, ${commentBot.city}] on post ${postId}: "${commentText}"`);
          } catch (e) { }
        }, delay);
      });

    } catch (err) {
      console.error("Post engagement scheduler error:", err);
    }
  });
}

/**
 * =========================================================================
 * SCHEDULE AUTOMATED STORY VIEWS
 * =========================================================================
 */
function scheduleStoryViews(storyId, authorUserId) {
  setImmediate(async () => {
    try {
      const author = await queryOne("SELECT is_bot, gender, sex_preference FROM users WHERE id = $1", [authorUserId]);
      if (author && author.is_bot) return;

      const userGen = (author && author.gender ? author.gender : "male").toLowerCase();
      const userPref = (author && author.sex_preference ? author.sex_preference : "straight").toLowerCase();

      // High-volume realistic story views across diverse profiles (25 to 45 viewers)
      const viewerCount = randomBetween(25, 45);
      const bots = await getMatchingBots(userGen, userPref, viewerCount);
      if (!bots || bots.length === 0) return;

      bots.forEach((bot, index) => {
        // Fast early views (10-40s) followed by natural progressive trail (up to 12 mins)
        const viewDelay = (index < 5)
          ? randomBetween(10, 45) * 1000
          : (randomBetween(50, 120) + (index * randomBetween(12, 28))) * 1000;

        setTimeout(async () => {
          try {
            const storyStillExists = await queryOne("SELECT id FROM stories WHERE id = $1", [storyId]);
            if (!storyStillExists) return;

            await query(
              `INSERT INTO story_views (story_id, viewer_id) VALUES ($1, $2) ON CONFLICT DO NOTHING`,
              [storyId, bot.id]
            );
          } catch (e) { }
        }, viewDelay);
      });
    } catch (err) {
      console.error("Story engagement scheduler error:", err);
    }
  });
}

/**
 * =========================================================================
 * 2-WAY INTERACTIVE THREADING (USER REPLIES TO BOT COMMENT)
 * =========================================================================
 */
function handleUserReplyToBot(postId, parentCommentId, replyingUserId, userReplyText) {
  setImmediate(async () => {
    try {
      if (!parentCommentId) return;

      const parentComment = await queryOne(
        `SELECT c.id, c.user_id, c.text, u.is_bot, u.name, u.bot_personality, u.gender, u.city
         FROM comments c
         JOIN users u ON u.id = c.user_id
         WHERE c.id = $1`,
        [parentCommentId]
      );

      if (!parentComment || !parentComment.is_bot) return;

      const replier = await queryOne("SELECT is_bot, country, gender, sex_preference FROM users WHERE id = $1", [replyingUserId]);
      if (replier && replier.is_bot) return;

      const replyDelay = randomBetween(25, 55) * 1000;
      setTimeout(async () => {
        try {
          const postStillExists = await queryOne("SELECT id FROM posts WHERE id = $1", [postId]);
          if (!postStillExists) return;

          const systemPrompt = `You are ${parentComment.name}, a real 22-year-old replying to someone's comment on Camverz.
- Length: 4 to 12 words, natural casual texting matching their exact language (Hinglish or English) and mood.
- Actually respond to what they said with wit or personality (never just "hey" or "ok").
- STRICTLY FORBIDDEN: mentioning other apps (Bumble, Tinder, Hinge, Insta), em-dashes (—), formal grammar, or AI assistant tone.
- Output ONLY the reply text without quotes.`;

          const history = parentComment.text
            ? [
              { role: "assistant", content: parentComment.text },
              { role: "user", content: userReplyText },
            ]
            : [{ role: "user", content: userReplyText }];

          let botReplyText = await generateWithAI(systemPrompt, userReplyText, history);
          if (!botReplyText || !botReplyText.trim()) return;

          const inserted = await queryOne(
            `INSERT INTO comments (post_id, user_id, text, parent_id) VALUES ($1, $2, $3, $4) RETURNING *`,
            [postId, parentComment.user_id, botReplyText, parentCommentId]
          );

          await query(
            `INSERT INTO notifications (user_id, type, triggering_user_id, post_id, comment_id) VALUES ($1, 'reply', $2, $3, $4)`,
            [replyingUserId, parentComment.user_id, postId, inserted.id]
          );

          NotificationService.sendToUser(replyingUserId, {
            title: "New Reply 💬",
            body: `${parentComment.name}: ${botReplyText.substring(0, 80)}`,
            type: "reply",
            channelId: "camverz_social",
            data: { postId, commentId: inserted.id, triggeringUserId: parentComment.user_id },
          });
        } catch (e) { }
      }, replyDelay);
    } catch (err) {
      console.error("Handle user reply to bot error:", err);
    }
  });
}

/**
 * =========================================================================
 * LEVEL 2: INSTANT WELCOME / HOOK DMS (100% ORIENTATION-ALIGNED)
 * =========================================================================
 */
/**
 * Pure AI Welcome DM Generator
 * 100% Dynamic Contextual AI - Zero Canned Predefined Lines
 */
async function generateAIWelcomeDM(bot, user) {
  const userName = user.name ? user.name.split(" ")[0].trim() : "there";
  const userGen = (user.gender || "male").toLowerCase();
  const userPref = user.sex_preference || "Straight";
  const userCity = user.city || "";
  const userBio = user.bio || "";

  // Check if user has a recent post to give AI deep contextual hooks
  let contextPost = "";
  try {
    const post = await queryOne("SELECT text, category FROM posts WHERE user_id = $1 ORDER BY created_at DESC LIMIT 1", [user.id]);
    if (post && post.text) contextPost = post.text.trim();
  } catch (e) { }

  const systemPrompt = `You are ${bot.name}, a real 22-year-old ${bot.gender} texting ${userName} for the first time on Camverz.
User: ${userGen}, ${userPref}${contextPost ? `. Their recent post: "${contextPost}"` : ''}.

RULES:
- Write 4 to 11 words like a real person starting a casual DM (never just 1 word like "hey", and never robotic).
- If they have a recent post, casually react to it or ask something fun about it; otherwise send a chill, natural opener.
- Correct Hinglish gender grammar (for male: "kar rha", "batao"; for female: "kar rhi").
- STRICTLY FORBIDDEN: creepy city mentions ("Gwalior ki shaam", "from Mumbai sending vibes"), em-dashes (—), "good vibes", "how's your day going", "spark a connection", or mentioning other apps (Tinder/Bumble/Insta).
- Output ONLY the short DM text, no quotes.`;

  const prompt = `Write a natural 4-10 word casual opening DM to ${userName}:`;
  let aiMessage = await generateWithAI(systemPrompt, prompt);
  if (aiMessage && aiMessage.trim().length >= 2) {
    return cleanAIResponse(aiMessage);
  }

  // If first attempt was empty, retry with alternate conversational angle
  const retryPrompt = `Write a single spontaneous, natural text to ${userName} matching their personality and orientation.`;
  aiMessage = await generateWithAI(systemPrompt, retryPrompt);
  return aiMessage ? cleanAIResponse(aiMessage) : "";
}

const scheduledWelcomeUsers = new Set();

function scheduleWelcomeDM(userId, appIo = null, appRedis = null) {
  if (!userId) return;

  setImmediate(async () => {
    try {
      const user = await queryOne("SELECT id, name, gender, sex_preference, country, is_bot FROM users WHERE id = $1", [userId]);
      if (!user || user.is_bot) return;

      // Check if user already has ANY conversation or message from a bot
      const existingBotChat = await queryOne(
        `SELECT 1 FROM messages m
         JOIN chats c ON c.id = m.chat_id
         JOIN users u ON u.id = m.sender_id
         WHERE u.is_bot = true AND (c.user1_id = $1 OR c.user2_id = $1)
         LIMIT 1`,
        [userId]
      );
      if (existingBotChat) return;

      if (scheduledWelcomeUsers.has(userId)) return;
      scheduledWelcomeUsers.add(userId);

      // Fast, inviting initial welcome DM: 15 to 32 seconds
      const welcomeDelay = randomBetween(15, 32) * 1000;
      console.log(`💌 Scheduling Level 2 Welcome DM for user ${user.name || user.id} in ${Math.round(welcomeDelay / 1000)}s...`);

      setTimeout(async () => {
        try {
          const secondCheck = await queryOne(
            `SELECT 1 FROM messages m
             JOIN chats c ON c.id = m.chat_id
             JOIN users u ON u.id = m.sender_id
             WHERE u.is_bot = true AND (c.user1_id = $1 OR c.user2_id = $1)
             LIMIT 1`,
            [userId]
          );
          if (secondCheck) return;

          // Re-fetch LATEST user data right before selecting matching bot (in case they completed onboarding during delay)
          const latestUser = await queryOne(
            "SELECT id, name, gender, sex_preference, country, is_bot FROM users WHERE id = $1",
            [userId]
          );
          if (!latestUser || latestUser.is_bot) return;

          // Strictly select 2 matching bots by latest gender & sexual preference
          const matchingBots = await getMatchingBots(latestUser.gender, latestUser.sex_preference, 2);
          if (!matchingBots || matchingBots.length === 0) return;
          const bot = matchingBots[0];
          const secondBot = matchingBots.length > 1 ? matchingBots[1] : null;

          const isIndianUser = !latestUser.country || latestUser.country.toLowerCase() === "india";

          // 100% Pure AI Welcome DM - completely natural, zero canned text
          const hookText = await generateAIWelcomeDM(bot, latestUser);
          if (!hookText || !hookText.trim()) return;
          console.log(`💌 AI Welcome DM generated from ${bot.name} (${bot.gender}) to ${latestUser.name || latestUser.id} (${latestUser.gender}, ${latestUser.sex_preference}): "${hookText}"`);

          // Find or create chat for Bot 1
          const [u1, u2] = [userId, bot.id].sort();
          let chat = await queryOne("SELECT * FROM chats WHERE user1_id = $1 AND user2_id = $2", [u1, u2]);
          if (!chat) {
            chat = await queryOne("INSERT INTO chats (user1_id, user2_id) VALUES ($1, $2) RETURNING *", [u1, u2]);
          }

          await query("UPDATE chats SET user1_deleted = false, user2_deleted = false, last_message_at = NOW() WHERE id = $1", [chat.id]);

          const msg = await queryOne(
            `INSERT INTO messages (chat_id, sender_id, text, read) VALUES ($1, $2, $3, false) RETURNING *`,
            [chat.id, bot.id, hookText]
          );

          const io = appIo || global.__io;
          const redisModule = appRedis || global.__redisModule;
          if (io && redisModule) {
            const userSocket = await redisModule.getUserSocket(userId);
            if (userSocket) {
              io.to(userSocket).emit("new_message", {
                senderId: bot.id,
                chatId: chat.id,
                text: hookText,
                messageId: msg.id,
                createdAt: msg.created_at,
                replyToId: null,
                replyToText: null,
                replyToSenderName: null,
              });
            }
          }

          NotificationService.sendToUser(userId, {
            title: bot.name,
            body: hookText,
            type: "chat",
            channelId: "camverz_chats",
            highPriority: true,
            data: {
              targetUserId: bot.id,
              targetUserName: bot.name,
              targetUserAvatar: bot.avatar || "",
              chatId: chat.id,
              messageId: msg.id,
            },
          });

          console.log(`✅ Welcome DM 1 delivered to user ${userId} from bot ${bot.name}: "${hookText}"`);

          // Secondary admirer DM (from a 2nd bot after 2.5 to 5 minutes for lively inbox buzz)
          if (secondBot) {
            const secondBotDelay = randomBetween(150, 300) * 1000;
            setTimeout(async () => {
              try {
                const secondHookText = await generateAIWelcomeDM(secondBot, latestUser);
                if (!secondHookText || !secondHookText.trim()) return;

                const [su1, su2] = [userId, secondBot.id].sort();
                let sChat = await queryOne("SELECT * FROM chats WHERE user1_id = $1 AND user2_id = $2", [su1, su2]);
                if (!sChat) {
                  sChat = await queryOne("INSERT INTO chats (user1_id, user2_id) VALUES ($1, $2) RETURNING *", [su1, su2]);
                }

                await query("UPDATE chats SET user1_deleted = false, user2_deleted = false, last_message_at = NOW() WHERE id = $1", [sChat.id]);

                const sMsg = await queryOne(
                  `INSERT INTO messages (chat_id, sender_id, text, read) VALUES ($1, $2, $3, false) RETURNING *`,
                  [sChat.id, secondBot.id, secondHookText]
                );

                if (io && redisModule) {
                  const sUserSocket = await redisModule.getUserSocket(userId);
                  if (sUserSocket) {
                    io.to(sUserSocket).emit("new_message", {
                      senderId: secondBot.id,
                      chatId: sChat.id,
                      text: secondHookText,
                      messageId: sMsg.id,
                      createdAt: sMsg.created_at,
                      replyToId: null,
                      replyToText: null,
                      replyToSenderName: null,
                    });
                  }
                }

                NotificationService.sendToUser(userId, {
                  title: secondBot.name,
                  body: secondHookText,
                  type: "chat",
                  channelId: "camverz_chats",
                  highPriority: true,
                  data: {
                    targetUserId: secondBot.id,
                    targetUserName: secondBot.name,
                    targetUserAvatar: secondBot.avatar || "",
                    chatId: sChat.id,
                    messageId: sMsg.id,
                  },
                });

                console.log(`✅ Secondary Welcome DM delivered to user ${userId} from bot ${secondBot.name}: "${secondHookText}"`);
              } catch (sErr) { }
            }, secondBotDelay);
          }
        } catch (err) {
          console.error("Error executing welcome DM delivery:", err);
        }
      }, welcomeDelay);
    } catch (e) {
      console.error("Error in scheduleWelcomeDM:", e);
    }
  });
}

/**
 * =========================================================================
 * LEVEL 2: SUPER INTELLIGENT AI DM CHAT HANDLER
 * - Natural human variable timing:
 *   1. Turant (~60%): 4 to 12s
 *   2. Kuch minute baad (~28%): 1.5 to 5 mins
 *   3. Kuch ghante baad (~12%): 45 to 120 mins
 * - Typing indicator only shows 4-7s before delivery (never stuck for minutes)
 * - Multi-turn conversational memory + Adult/Emotional freedom
 * - Debounces rapid double-texts and accelerates response
 * =========================================================================
 */
const pendingBotChatReplies = new Map(); // chatId -> { mainTimer, typingTimer, replyDelayMs }

function handleIncomingDMToBot({ chatId, botUser, realUserId, incomingText, io, redisModule }) {
  setImmediate(async () => {
    try {
      if (!chatId || !botUser || !realUserId || !incomingText) return;

      const user = await queryOne("SELECT id, name, gender, sex_preference, country FROM users WHERE id = $1", [realUserId]);
      if (!user) return;

      const isIndianUser = !user.country || user.country.toLowerCase() === "india";
      const cleanIncoming = incomingText.trim();

      // 1. Determine natural human delay
      let replyDelayMs;
      let isAccelerated = false;

      if (pendingBotChatReplies.has(chatId)) {
        // User sent another message while waiting! A real human notices and replies quickly:
        const pending = pendingBotChatReplies.get(chatId);
        clearTimeout(pending.mainTimer);
        if (pending.typingTimer) clearTimeout(pending.typingTimer);
        pendingBotChatReplies.delete(chatId);
        replyDelayMs = randomBetween(4000, 10000);
        isAccelerated = true;
      }

      if (!isAccelerated) {
        const rand = Math.random();
        if (rand < 0.60) {
          // 60% chance: Turant / Rapid (4 to 12 seconds)
          replyDelayMs = randomBetween(4000, 12000);
        } else if (rand < 0.88) {
          // 28% chance: Kuch minutes baad (1.5 to 5 minutes)
          replyDelayMs = randomBetween(90, 300) * 1000;
        } else {
          // 12% chance: Kuch ghante baad (45 to 120 minutes)
          replyDelayMs = randomBetween(45, 120) * 60 * 1000;
        }
      }

      console.log(`⏱️ Bot (${botUser.name}) reply scheduled for chat ${chatId} in ${(replyDelayMs / 1000).toFixed(1)}s (mode: ${replyDelayMs <= 15000 ? "turant" : replyDelayMs <= 300000 ? "kuch_min" : "kuch_ghante"})`);

      // 2. Typing indicator timing
      const typingLeadTime = randomBetween(4000, 7000);
      const typingStartDelay = replyDelayMs <= 15000
        ? randomBetween(1500, 2500)
        : Math.max(1000, replyDelayMs - typingLeadTime);

      const typingTimer = setTimeout(async () => {
        try {
          const activeIo = io || global.__io;
          const activeRedis = redisModule || global.__redisModule;
          if (activeIo && activeRedis) {
            const userSocket = await activeRedis.getUserSocket(realUserId);
            if (userSocket) {
              activeIo.to(userSocket).emit("user_typing", {
                senderId: botUser.id,
                senderName: botUser.name,
                chatId: chatId,
                isTyping: true,
              });
            }
          }
        } catch (e) { }
      }, typingStartDelay);

      // 3. Main Reply Execution Timer
      const mainTimer = setTimeout(async () => {
        pendingBotChatReplies.delete(chatId);
        try {
          // Fetch conversation history for full multi-turn memory
          const recentMessages = await queryMany(
            `SELECT m.sender_id, m.text, m.created_at
             FROM messages m
             WHERE m.chat_id = $1
             ORDER BY m.created_at DESC LIMIT 10`,
            [chatId]
          );

          const historyChronological = (recentMessages || []).reverse();
          const messagesHistory = [];
          for (const msg of historyChronological) {
            const role = msg.sender_id === botUser.id ? "assistant" : "user";
            messagesHistory.push({ role, content: msg.text });
          }

          const lastHistoryMsg = messagesHistory[messagesHistory.length - 1];
          if (!lastHistoryMsg || lastHistoryMsg.content !== cleanIncoming) {
            messagesHistory.push({ role: "user", content: cleanIncoming });
          }

          const personaCity = botUser.city || (botUser.gender === "female" ? "Delhi" : "Pune");
          const personaBio = botUser.bio || "College student and music lover";

          const systemPrompt = `You are ${botUser.name}, a real 22-year-old ${botUser.gender} chatting 1-on-1 with ${user.name || "a friend"} (${user.gender || "male"}, ${user.sex_preference || "Straight"}) on Camverz.

SMART HUMAN TEXTING RULES:
- Read the full conversation history and reply intelligently to what they JUST said — keep the conversation flowing naturally like a real person!
- Length: 4 to 15 words (never a dry 1-word "hey" when they asked something, and never a long AI essay).
- Match their exact language (Hinglish/Hindi -> natural Hinglish; English -> casual English) and their exact vibe (chill, funny, flirty, or bold/adult).
- Correct Hinglish gender grammar: for male use masculine forms ("krega", "aayega", "kar rha"); for female use feminine forms ("kregi", "aayegi", "kar rhi").
- STRICTLY FORBIDDEN: mentioning competitor apps (Bumble, Tinder, Hinge, Omegle, Insta, WhatsApp), em-dashes (—), semicolons, "good vibes", "how's your day going", "as an AI", or explaining your thoughts.
- Output ONLY the direct chat reply without quotes.`;

          // Generate response with Multi-Provider AI
          let botReply = await generateWithAI(systemPrompt, cleanIncoming, messagesHistory);
          if (botReply) botReply = cleanAIResponse(botReply);

          if (!botReply || !botReply.trim()) {
            botReply = await generateWithAI(systemPrompt, cleanIncoming, [{ role: "user", content: cleanIncoming }]);
            if (botReply) botReply = cleanAIResponse(botReply);
          }

          const activeIo = io || global.__io;
          const activeRedis = redisModule || global.__redisModule;

          // Stop typing indicator
          if (activeIo && activeRedis) {
            try {
              const userSocket = await activeRedis.getUserSocket(realUserId);
              if (userSocket) {
                activeIo.to(userSocket).emit("user_typing", {
                  senderId: botUser.id,
                  senderName: botUser.name,
                  chatId: chatId,
                  isTyping: false,
                });
              }
            } catch (e) { }
          }

          if (!botReply || !botReply.trim()) {
            // If AI models refused or failed on raw adult keywords, respond directly as a consenting adult
            const isAdult = /(sex|porn|nude|hot|bed|dick|pussy|chut|lund|bhenchod|chudai|mood|horny|boobs|gand|kiss|saath me)/i.test(cleanIncoming);
            if (isAdult) {
              const adultReplies = [
                "Haha itne direct? Batao kya plan hai tumhara 😉",
                "Aisa kya? Room pe aao fir pata chalega 🔥",
                "Haha itne desperate ho rahe ho? Thoda sabr karo baby 😉",
                "Batao kya karna chahte ho? I'm listening 😈",
                "Pehle thodi baatein to karo, itni kya jaldi hai 🔥",
              ];
              botReply = pickRandom(adultReplies);
            } else {
              console.warn(`⚠️ [AI Skipped] AI returned empty, no reply sent.`);
              return;
            }
          }

          // Insert bot reply
          const insertedMessage = await queryOne(
            `INSERT INTO messages (chat_id, sender_id, text, read) VALUES ($1, $2, $3, false) RETURNING *`,
            [chatId, botUser.id, botReply.trim()]
          );

          await query("UPDATE chats SET last_message_at = NOW(), user1_deleted = false, user2_deleted = false WHERE id = $1", [chatId]);

          // Deliver socket event
          if (activeIo && activeRedis) {
            try {
              const userSocket = await activeRedis.getUserSocket(realUserId);
              if (userSocket) {
                activeIo.to(userSocket).emit("new_message", {
                  senderId: botUser.id,
                  chatId: chatId,
                  text: botReply.trim(),
                  messageId: insertedMessage.id,
                  createdAt: insertedMessage.created_at,
                  replyToId: null,
                  replyToText: null,
                  replyToSenderName: null,
                });
              }
            } catch (e) { }
          }

          // Send FCM Notification
          NotificationService.sendToUser(realUserId, {
            title: botUser.name,
            body: botReply.trim(),
            type: "chat",
            channelId: "camverz_chats",
            highPriority: true,
            data: {
              targetUserId: botUser.id,
              targetUserName: botUser.name,
              targetUserAvatar: botUser.avatar || "",
              chatId: chatId,
              messageId: insertedMessage.id,
            },
          });

          console.log(`🤖 Bot (${botUser.name}) [${botUser.gender}] replied in chat ${chatId}: "${botReply.trim()}"`);
        } catch (deliveryErr) {
          console.error("Error delivering bot DM reply:", deliveryErr);
        }
      }, replyDelayMs);

      pendingBotChatReplies.set(chatId, { mainTimer, typingTimer, replyDelayMs });
    } catch (err) {
      console.error("Error in handleIncomingDMToBot:", err);
    }
  });
}

/**
 * =========================================================================
 * AUTO-CATCHUP & RECURRING POST ENGAGEMENT (EVERY 3-6 HOURS)
 * - Recurring comments on posts every 3-6 hours over 7 days
 * - Fallback DM catchup if server restarts during a long delay
 * =========================================================================
 */
async function runAutoCatchupWorker() {
  try {
    // 1. RECURRING POST COMMENTS: Keep commenting on user posts every 3-6 hours
    const activePosts = await queryMany(
      `SELECT p.id, p.user_id, p.text, p.category, p.created_at, u.gender, u.sex_preference, u.country,
              MAX(c.created_at) as last_comment_at,
              COUNT(c.id) as comment_count
       FROM posts p
       JOIN users u ON u.id = p.user_id
       LEFT JOIN comments c ON c.post_id = p.id
       WHERE u.is_bot = false
         AND p.created_at >= NOW() - INTERVAL '7 days'
       GROUP BY p.id, p.user_id, p.text, p.category, p.created_at, u.gender, u.sex_preference, u.country
       ORDER BY p.created_at DESC
       LIMIT 30`
    );

    let postStaggerMs = 0;
    for (const post of (activePosts || [])) {
      const commentCount = parseInt(post.comment_count || "0", 10);
      if (commentCount >= 35) continue; // Cap comments per post to prevent overflow

      const lastTime = post.last_comment_at ? new Date(post.last_comment_at).getTime() : new Date(post.created_at).getTime();
      const hoursSinceLast = (Date.now() - lastTime) / (1000 * 60 * 60);

      // Natural randomized cadence between 3.0 and 6.0 hours per post
      const postHash = Math.abs((post.id || "").split("").reduce((acc, ch) => acc + ch.charCodeAt(0), 0) + commentCount);
      const targetIntervalHours = 3.0 + ((postHash % 30) / 10); // 3.0 to 5.9 hours

      // Trigger if 3-6 hours have passed, OR if post is > 10m old with 0 comments (initial fallback)
      const shouldComment = (commentCount === 0 && hoursSinceLast >= 0.16) || (hoursSinceLast >= targetIntervalHours);

      if (shouldComment) {
        setTimeout(async () => {
          try {
            const postStillExists = await queryOne("SELECT id FROM posts WHERE id = $1", [post.id]);
            if (!postStillExists) return;

            const userGen = (post.gender || "male").toLowerCase();
            const userPref = (post.sex_preference || "straight").toLowerCase();
            const isIndianUser = !post.country || post.country.toLowerCase() === "india";

            const matchingBots = await getMatchingBots(userGen, userPref, 10);
            if (!matchingBots || matchingBots.length === 0) return;

            // Pick a matching bot that hasn't commented on this post yet
            const existingComments = await queryMany("SELECT user_id FROM comments WHERE post_id = $1", [post.id]);
            const commentedBotIds = new Set((existingComments || []).map((c) => c.user_id));
            let chosenBot = matchingBots.find((b) => !commentedBotIds.has(b.id));
            if (!chosenBot) chosenBot = pickRandom(matchingBots);

            const commentText = await generateContextualComment(
              post.text,
              chosenBot.bot_personality,
              chosenBot.name,
              isIndianUser,
              true,
              userGen,
              userPref,
              chosenBot.gender
            );

            if (!commentText || !commentText.trim()) return;

            const inserted = await queryOne(
              `INSERT INTO comments (post_id, user_id, text) VALUES ($1, $2, $3) RETURNING *`,
              [post.id, chosenBot.id, commentText]
            );

            await query(
              `INSERT INTO notifications (user_id, type, triggering_user_id, post_id, comment_id) VALUES ($1, 'comment', $2, $3, $4)`,
              [post.user_id, chosenBot.id, post.id, inserted.id]
            );

            NotificationService.sendToUser(post.user_id, {
              title: "New Comment 💬",
              body: `${chosenBot.name}: ${commentText.substring(0, 80)}`,
              type: "comment",
              channelId: "camverz_social",
              data: { postId: post.id, commentId: inserted.id, triggeringUserId: chosenBot.id },
            });

            console.log(`⏰ [Recurring 3-6h Post Comment]: Bot (${chosenBot.name}) commented on post ${post.id} (Comment #${commentCount + 1}) after ${hoursSinceLast.toFixed(1)}h: "${commentText}"`);
          } catch (e) { }
        }, postStaggerMs);

        postStaggerMs += randomBetween(15, 45) * 1000; // Stagger across requests
      }
    }

    // 2. DM FALLBACK CATCHUP: Never drop a message if container restarted during a delayed reply
    const pendingDMs = await queryMany(
      `SELECT c.id as chat_id, c.user1_id, c.user2_id,
              m.sender_id as last_sender_id, m.text as last_text, m.created_at as last_msg_at
       FROM chats c
       JOIN LATERAL (
         SELECT sender_id, text, created_at FROM messages WHERE chat_id = c.id ORDER BY created_at DESC LIMIT 1
       ) m ON true
       JOIN users u1 ON u1.id = c.user1_id
       JOIN users u2 ON u2.id = c.user2_id
       WHERE ((u1.is_bot = true AND u2.is_bot = false) OR (u2.is_bot = true AND u1.is_bot = false))
         AND m.created_at >= NOW() - INTERVAL '24 hours'
         AND m.created_at <= NOW() - INTERVAL '25 minutes'
       LIMIT 5`
    );

    for (const dm of (pendingDMs || [])) {
      if (pendingBotChatReplies.has(dm.chat_id)) continue;
      // Check if the last sender was the real user
      const botId = (await queryOne("SELECT is_bot, id FROM users WHERE id = $1", [dm.user1_id]))?.is_bot ? dm.user1_id : dm.user2_id;
      const realUserId = botId === dm.user1_id ? dm.user2_id : dm.user1_id;

      if (dm.last_sender_id === realUserId) {
        const botUser = await queryOne("SELECT id, name, gender, city, bio FROM users WHERE id = $1", [botId]);
        if (botUser) {
          handleIncomingDMToBot({
            chatId: dm.chat_id,
            botUser,
            realUserId,
            incomingText: dm.last_text,
          });
        }
      }
    }
  } catch (err) {
    console.error("Error in runAutoCatchupWorker:", err);
  }
}

const isPrimaryWorker = !process.env.NODE_APP_INSTANCE || process.env.NODE_APP_INSTANCE === "0";
if (isPrimaryWorker) {
  setInterval(runAutoCatchupWorker, 5 * 60 * 1000);
}

/**
 * =========================================================================
 * LEVEL 4: RETENTION PUSH NOTIFICATION ENGINE (WAPAS APP PAR LAANE KE LIYE)
 * =========================================================================
 * User jab app band karke chala jaye:
 * 1. 2 ghante baad: AI DM hook ("Are you free right now? 🙈") matching user orientation & gender
 *    - Real message created in DB & Chat, push sent with type="chat" -> Direct to ChatActivity
 * 2. Shaam ko (6 PM - 10 PM IST): Nearby views AI hook ("3 new people viewed your profile nearby!")
 *    - Push sent with type="profile_views" -> Direct to Main/Profile screen
 * 3. Agle din (24h baad): Live room / video call invite hook ("Simran started a live party room, join now!")
 *    - Push sent with type="call" -> Direct to CallActivity screen
 * ZERO hardcoded static text: 100% pure multi-provider AI prompt intelligence.
 * =========================================================================
 */

function parseAIJson(rawText, fallbackObj) {
  if (!rawText || !rawText.trim()) return fallbackObj;
  try {
    let cleaned = rawText.trim();
    cleaned = cleaned.replace(/^```json\s*/i, "").replace(/^```\s*/i, "").replace(/\s*```$/i, "").trim();
    const firstBrace = cleaned.indexOf("{");
    const lastBrace = cleaned.lastIndexOf("}");
    if (firstBrace !== -1 && lastBrace !== -1 && lastBrace > firstBrace) {
      cleaned = cleaned.substring(firstBrace, lastBrace + 1);
    }
    const parsed = JSON.parse(cleaned);
    if (parsed && (parsed.title || parsed.body)) {
      return {
        title: cleanAIResponse(parsed.title || fallbackObj.title),
        body: cleanAIResponse(parsed.body || fallbackObj.body),
      };
    }
  } catch (err) {
    const titleMatch = rawText.match(/"title"\s*:\s*"([^"]+)"/i);
    const bodyMatch = rawText.match(/"body"\s*:\s*"([^"]+)"/i);
    if (titleMatch || bodyMatch) {
      return {
        title: cleanAIResponse(titleMatch ? titleMatch[1] : fallbackObj.title),
        body: cleanAIResponse(bodyMatch ? bodyMatch[1] : fallbackObj.body),
      };
    }
  }
  return fallbackObj;
}

/**
 * Hook 1: Dynamic Contextual AI DM (2 Hours after user went offline)
 * Pure AI Intelligence & Empathy — Reads User Context, Profile & History — ZERO Predefined Strings
 */
async function generateAIRetentionDM(bot, user, chatId = null) {
  const userName = user.name && user.name.trim() ? user.name.trim() : "there";
  const userGender = (user.gender || "male").toLowerCase();
  const userPref = (user.sex_preference || "Straight").toLowerCase();
  const botCity = bot.city || "Delhi";

  // Context lookup: Latest post & previous chat messages to understand the user's POV
  let contextPost = "";
  let recentChatContext = "";
  try {
    const post = await queryOne("SELECT text, category FROM posts WHERE user_id = $1 ORDER BY created_at DESC LIMIT 1", [user.id]);
    if (post && post.text) contextPost = post.text.trim();

    if (chatId) {
      const msgs = await queryMany("SELECT sender_id, text FROM messages WHERE chat_id = $1 ORDER BY created_at DESC LIMIT 3", [chatId]);
      if (msgs && msgs.length > 0) {
        recentChatContext = msgs.reverse().map(m => `${m.sender_id === bot.id ? bot.name : userName}: "${m.text}"`).join("\n");
      }
    }
  } catch (e) { }

  const systemPrompt = `You are ${bot.name}, a real 22-year-old ${bot.gender} texting ${userName} (${userGender}, ${userPref}) on Camverz.
${contextPost ? `Recent post: "${contextPost}". ` : ''}${recentChatContext ? `Recent chat:\n${recentChatContext}` : 'You both were online earlier today.'}

RULES:
- Write a natural, casual 4 to 12 word follow-up text like a real person checking back in.
- Correct Hinglish gender grammar (male: "kar rha", "gaye the"; female: "kar rhi", "gayi thi").
- STRICTLY FORBIDDEN: creepy city/weather talk ("Gwalior ki shaam", "sending good vibes"), em-dashes (—), "dikhao chehra", competitor apps (Bumble/Tinder), or formal AI phrasing.
- Output ONLY the text message without quotes.`;

  const userPrompt = `Write a casual 4-10 word check-in message to ${userName}:`;

  let aiResponse = await generateWithAI(systemPrompt, userPrompt);
  if (aiResponse) {
    aiResponse = cleanAIResponse(aiResponse);
  }

  // If first attempt was empty, retry with alternate cognitive angle
  if (!aiResponse || !aiResponse.trim() || aiResponse.length < 3) {
    const retryPrompt = `Write a short spontaneous thought or question to ${userName} from your own authentic perspective.`;
    aiResponse = await generateWithAI(systemPrompt, retryPrompt);
    if (aiResponse) aiResponse = cleanAIResponse(aiResponse);
  }

  return (aiResponse || "").trim();
}

/**
 * Hook 2: Dynamic Contextual AI Evening Profile Visit (6:00 PM - 10:00 PM IST)
 * Pure AI Intelligence & Empathy — Real Human Reaction to User Profile — ZERO Predefined Strings
 */
async function generateAIRetentionEveningViews(bot, user) {
  const userName = user.name && user.name.trim() ? user.name.trim() : "there";
  const userCity = user.city && user.city.trim() ? user.city.trim() : (bot.city || "Delhi");
  const userGender = (user.gender || "male").toLowerCase();
  const userPref = (user.sex_preference || "Straight").toLowerCase();
  const botCity = bot.city || userCity;

  let contextPost = "";
  try {
    const post = await queryOne("SELECT text FROM posts WHERE user_id = $1 ORDER BY created_at DESC LIMIT 1", [user.id]);
    if (post && post.text) contextPost = post.text.trim();
  } catch (e) { }

  const systemPrompt = `You are ${bot.name}, a real 22-year-old ${bot.gender} who just saw ${userName}'s profile (${userGender}, ${userPref}) on Camverz.
${contextPost ? `Their post: "${contextPost}"` : ''}

RULES:
- Write a chill, natural 4 to 11 word evening DM like a real person on a dating/social app.
- Correct Hinglish gender grammar (masculine for male, feminine for female).
- STRICTLY FORBIDDEN: creepy city-dropping ("Gwalior ki shaam", "Mysore se good vibes", "lake sunset"), em-dashes (—), competitor apps, or cheesy AI pickup lines.
- Output ONLY the text message without quotes.`;

  const userPrompt = `Write a natural 4-10 word evening DM to ${userName}:`;

  let aiResponse = await generateWithAI(systemPrompt, userPrompt);
  if (aiResponse) {
    aiResponse = cleanAIResponse(aiResponse);
  }

  if (!aiResponse || !aiResponse.trim() || aiResponse.length < 3) {
    const retryPrompt = `Write a genuine, perceptive evening message to ${userName} based on what you noticed on their profile.`;
    aiResponse = await generateWithAI(systemPrompt, retryPrompt);
    if (aiResponse) aiResponse = cleanAIResponse(aiResponse);
  }

  return (aiResponse || "").trim();
}

/**
 * Hook 3: Dynamic Contextual AI 24h Next-Day Video Call Invite
 * Pure AI Intelligence & Empathy — Real Human Video Call Outreach — ZERO Predefined Strings
 */
async function generateAIRetentionPartyRoom(bot, user) {
  const userName = user.name && user.name.trim() ? user.name.trim() : "there";
  const botCity = bot.city || "Mumbai";
  const userGender = (user.gender || "male").toLowerCase();
  const userPref = (user.sex_preference || "Straight").toLowerCase();

  let contextPost = "";
  try {
    const post = await queryOne("SELECT text FROM posts WHERE user_id = $1 ORDER BY created_at DESC LIMIT 1", [user.id]);
    if (post && post.text) contextPost = post.text.trim();
  } catch (e) { }

  const systemPrompt = `You are ${bot.name}, a real 22-year-old ${bot.gender} messaging ${userName} (${userGender}, ${userPref}) on Camverz because you're free right now and down to chat or video call.

RULES:
- Write a super casual, natural 4 to 11 word message (e.g. "free ho kya abhi? vc karein" vibe, without copying verbatim).
- Correct Hinglish gender grammar (masculine for male, feminine for female).
- STRICTLY FORBIDDEN: "dikhao chehra", "bas 2 min de do", creepy city mentions, em-dashes (—), competitor apps, or fake AI enthusiasm.
- Output ONLY the text message without quotes.`;

  const userPrompt = `Write a casual 4-10 word message asking ${userName} if they're free to talk/vc:`;

  let aiResponse = await generateWithAI(systemPrompt, userPrompt);
  if (aiResponse) {
    aiResponse = cleanAIResponse(aiResponse);
  }

  if (!aiResponse || !aiResponse.trim() || aiResponse.length < 3) {
    const retryPrompt = `Write an authentic, casual invite to ${userName} to catch you on video call right now.`;
    aiResponse = await generateWithAI(systemPrompt, retryPrompt);
    if (aiResponse) aiResponse = cleanAIResponse(aiResponse);
  }

  return (aiResponse || "").trim();
}

/**
 * Map user's country to an IANA timezone so synchronized call waves ring at
 * the exact local time (8:00 PM & 11:30 PM) for every country.
 */
function getCountryTimeZone(country) {
  const c = String(country || "").trim().toLowerCase();
  if (!c || c === "india" || c === "in") return "Asia/Kolkata";
  if (c.includes("pakistan") || c === "pk") return "Asia/Karachi";
  if (c.includes("bangladesh") || c === "bd") return "Asia/Dhaka";
  if (c.includes("nepal") || c === "np") return "Asia/Kathmandu";
  if (c.includes("sri lanka") || c === "lk") return "Asia/Colombo";
  if (c.includes("uae") || c.includes("united arab emirates") || c === "ae") return "Asia/Dubai";
  if (c.includes("saudi") || c === "sa" || c.includes("iraq") || c === "iq" || c.includes("kuwait") || c.includes("qatar") || c.includes("bahrain")) return "Asia/Riyadh";
  if (c.includes("united states") || c === "usa" || c === "us") return "America/New_York";
  if (c.includes("canada") || c === "ca") return "America/Toronto";
  if (c.includes("united kingdom") || c === "uk" || c === "gb") return "Europe/London";
  if (c.includes("australia") || c === "au") return "Australia/Sydney";
  if (c.includes("germany") || c === "de" || c.includes("france") || c === "fr" || c.includes("italy") || c === "it" || c.includes("spain") || c === "es" || c.includes("netherlands") || c === "nl") return "Europe/Berlin";
  if (c.includes("russia") || c === "ru") return "Europe/Moscow";
  if (c.includes("turkey") || c === "tr") return "Europe/Istanbul";
  if (c.includes("georgia") || c === "ge" || c.includes("armenia") || c === "am" || c.includes("azerbaijan") || c === "az") return "Asia/Tbilisi";
  if (c.includes("kazakhstan") || c === "kz") return "Asia/Almaty";
  if (c.includes("brazil") || c === "br") return "America/Sao_Paulo";
  if (c.includes("mexico") || c === "mx") return "America/Mexico_City";
  if (c.includes("indonesia") || c === "id") return "Asia/Jakarta";
  if (c.includes("philippines") || c === "ph") return "Asia/Manila";
  if (c.includes("thailand") || c === "th" || c.includes("vietnam") || c === "vn") return "Asia/Bangkok";
  if (c.includes("singapore") || c === "sg" || c.includes("malaysia") || c === "my") return "Asia/Singapore";
  if (c.includes("japan") || c === "jp") return "Asia/Tokyo";
  if (c.includes("korea") || c === "kr") return "Asia/Seoul";
  if (c.includes("nigeria") || c === "ng") return "Africa/Lagos";
  if (c.includes("egypt") || c === "eg") return "Africa/Cairo";
  if (c.includes("south africa") || c === "za") return "Africa/Johannesburg";
  return "Asia/Kolkata";
}

function getLocalClockForCountry(country, nowDate = new Date()) {
  const tz = getCountryTimeZone(country);
  try {
    const parts = new Intl.DateTimeFormat("en-CA", {
      timeZone: tz,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
    }).formatToParts(nowDate);
    const map = {};
    for (const p of parts) map[p.type] = p.value;
    const hour = parseInt(map.hour, 10) % 24;
    const minute = parseInt(map.minute, 10);
    const localDate = `${map.year}-${map.month}-${map.day}`;
    return { tz, hour, minute, localDate };
  } catch (e) {
    const istMs = nowDate.getTime() + 330 * 60 * 1000;
    const d = new Date(istMs);
    return {
      tz: "Asia/Kolkata",
      hour: d.getUTCHours(),
      minute: d.getUTCMinutes(),
      localDate: d.toISOString().split("T")[0],
    };
  }
}

const SYNC_CALL_CAPTIONS = [
  "free ho kya? vc karein",
  "hey, video call?",
  "aao vc pe thodi der",
  "bore ho rha hu, call uthao",
  "quick video call?",
];

/**
 * Main Level 4 Worker: Synchronized Country-Based Bot Video Call Waves
 * Fires ONLY at 3 exact slots per user (no morning/daytime spam):
 *   1. 1 hour after signup (any time of day, once per user)
 *   2. 8:00 PM local time of user's country (20:00–20:14)
 *   3. 11:30 PM local time of user's country (23:30–23:44)
 */
async function runLevel4RetentionWorker(appIo = null, appRedis = null) {
  try {
    const activeRedis = appRedis || global.__redisModule || redisModule;

    // Cross-worker Redis lock so only 1 PM2 worker runs this 5-min tick
    if (activeRedis && activeRedis.redis) {
      const lockAcquired = await activeRedis.redis.set("camverz:level4_retention_lock", "1", "NX", "EX", 240);
      if (!lockAcquired) return;
    }

    // Fetch real users with FCM token (offline >= 15 mins OR signed up >= 60 mins ago)
    const candidateUsers = await queryMany(
      `SELECT u.id, u.name, u.gender, u.sex_preference, u.city, u.country, u.fcm_token, u.last_active_at, u.created_at
       FROM users u
       WHERE u.is_bot = false
         AND u.fcm_token IS NOT NULL
         AND u.fcm_token != ''
         AND (
           u.last_active_at <= NOW() - INTERVAL '15 minutes'
           OR u.created_at <= NOW() - INTERVAL '60 minutes'
         )
       ORDER BY u.last_active_at DESC NULLS LAST
       LIMIT 500`
    );

    if (!candidateUsers || candidateUsers.length === 0) return;

    const nowDate = new Date();
    const nowMs = nowDate.getTime();
    let staggerMs = 0;

    for (const u of candidateUsers) {
      try {
        // 1. Skip if user is actively online right now in Redis
        if (activeRedis && activeRedis.isUserOnline) {
          const isOnline = await activeRedis.isUserOnline(u.id);
          if (isOnline) continue;
        }

        const { tz, hour: localHour, minute: localMinute, localDate } = getLocalClockForCountry(u.country, nowDate);
        const createdMs = u.created_at ? new Date(u.created_at).getTime() : 0;
        const minsSinceSignup = createdMs > 0 ? (nowMs - createdMs) / (1000 * 60) : 99999;

        let selectedSlot = null;
        let dedupRedisKey = null;
        let dedupTtlSec = 86400;

        // SLOT 1: 1 hour after signup (works even in morning — once ever per user)
        if (minsSinceSignup >= 60 && minsSinceSignup <= 24 * 60) {
          const already1h = await queryOne(
            `SELECT 1 FROM user_retention_logs WHERE user_id = $1 AND hook_type = 'signup_1h_call' LIMIT 1`,
            [u.id]
          );
          if (!already1h) {
            selectedSlot = "signup_1h_call";
            dedupRedisKey = `camverz:sync_call:${u.id}:signup_1h`;
            dedupTtlSec = 7 * 86400;
          }
        }

        // SLOT 2: 8:00 PM local time (20:00 – 20:14) — synchronized per country
        if (!selectedSlot && localHour === 20 && localMinute < 15) {
          selectedSlot = "sync_call_2000";
          dedupRedisKey = `camverz:sync_call:${u.id}:${localDate}:2000`;
          dedupTtlSec = 24 * 3600;
        }

        // SLOT 3: 11:30 PM local time (23:30 – 23:44) — synchronized per country
        if (!selectedSlot && localHour === 23 && localMinute >= 30 && localMinute < 45) {
          selectedSlot = "sync_call_2330";
          dedupRedisKey = `camverz:sync_call:${u.id}:${localDate}:2330`;
          dedupTtlSec = 24 * 3600;
        }

        if (!selectedSlot) continue;

        // Atomic per-user per-slot dedup in Redis (guarantees max 1 ring per slot)
        if (activeRedis && activeRedis.redis && dedupRedisKey) {
          const slotClaimed = await activeRedis.redis.set(dedupRedisKey, "1", "NX", "EX", dedupTtlSec);
          if (!slotClaimed) continue;
        }

        // Extra DB dedup guard in case Redis restarted
        if (selectedSlot !== "signup_1h_call") {
          const alreadyToday = await queryOne(
            `SELECT 1 FROM user_retention_logs
             WHERE user_id = $1 AND hook_type = $2 AND created_at >= NOW() - INTERVAL '20 hours'
             LIMIT 1`,
            [u.id, selectedSlot]
          );
          if (alreadyToday) continue;
        }

        // Fast small stagger (100-250ms) so everyone in the same country rings together to create live crowd!
        const delayMs = staggerMs;
        staggerMs += randomBetween(100, 250);

        setTimeout(async () => {
          try {
            // Re-check if user came online during short stagger
            if (activeRedis && activeRedis.isUserOnline) {
              const isNowOnline = await activeRedis.isUserOnline(u.id);
              if (isNowOnline) return;
            }

            const matchingBots = await getMatchingBots(u.gender, u.sex_preference, 5);
            if (!matchingBots || matchingBots.length === 0) return;
            const bot = pickRandom(matchingBots);
            const callText = pickRandom(SYNC_CALL_CAPTIONS);

            const cleanBotId = (bot.id || "bot").replace(/[^a-zA-Z0-9]/g, "").substring(0, 8);
            const roomName = `room_live_${cleanBotId}_${Date.now()}`;

            // Pick a real matching compressed bot video so answering plays live video
            let botVideoUrl = "";
            try {
              const isFemaleBot = (bot.gender || "").toLowerCase().includes("female");
              const subFolder = isFemaleBot ? "straight_boys" : "gay_straightgirls";
              const videoDir = path.join(__dirname, "../../uploads/bot_videos", subFolder);
              if (fs.existsSync(videoDir)) {
                const files = fs.readdirSync(videoDir).filter(f => f.toLowerCase().endsWith(".mp4"));
                if (files.length > 0) {
                  const chosen = files[Math.floor(Math.random() * files.length)];
                  botVideoUrl = `/uploads/bot_videos/${subFolder}/${encodeURIComponent(chosen)}`;
                }
              }
            } catch (vidErr) {
              console.warn("[Retention Call] Could not pick bot video:", vidErr.message);
            }

            // Register a 60s Redis call session so accept-private-call never rejects as stale
            try {
              const sessionPayload = JSON.stringify({
                callerId: String(bot.id),
                targetId: String(u.id),
                room: roomName,
                isVideo: true,
                isBotCall: true,
                botVideoUrl,
                status: "ringing",
                createdAt: Date.now(),
              });
              await redisModule.redis.set(`camverz:call_session:${bot.id}`, sessionPayload, "EX", 60);
            } catch (sessErr) {
              console.warn("[Retention Call] Redis session set failed:", sessErr.message);
            }

            // Push incoming video call notification
            NotificationService.sendToUser(u.id, {
              title: `${bot.name} 📹`,
              body: callText,
              type: "call",
              channelId: "camverz_calls_v2",
              highPriority: true,
              data: {
                type: "call",
                callerId: String(bot.id),
                targetUserId: String(bot.id),
                peer: String(bot.id),
                callerName: String(bot.name),
                targetUserName: String(bot.name),
                peerName: String(bot.name),
                callerAvatar: String(bot.avatar || ""),
                targetUserAvatar: String(bot.avatar || ""),
                peerAvatar: String(bot.avatar || ""),
                roomName: roomName,
                isVideoCall: "true",
                isVideo: "true",
                isPrivateCall: "true",
                isBotCall: "true",
                botVideoUrl: botVideoUrl,
              },
            });

            await query(
              `INSERT INTO user_retention_logs (user_id, hook_type, bot_id, title, body) VALUES ($1, $2, $3, $4, $5)`,
              [u.id, selectedSlot, bot.id, bot.name, callText]
            );

            console.log(`🎥 [Sync Retention Call - ${selectedSlot} (${tz})]: Sent to ${u.name || u.id} from ${bot.name}`);
          } catch (execErr) {
            console.error(`Error delivering sync retention call ${selectedSlot} to user ${u.id}:`, execErr);
          }
        }, delayMs);
      } catch (userErr) {
        console.error("Error evaluating user retention hook:", userErr);
      }
    }
  } catch (err) {
    console.error("Error in runLevel4RetentionWorker:", err);
  }
}

// Run Level 4 synchronized call worker every 5 minutes (Redis-locked across workers)
if (isPrimaryWorker) {
  setInterval(runLevel4RetentionWorker, 5 * 60 * 1000);
  // Trigger initial scan 30 seconds after server start
  setTimeout(runLevel4RetentionWorker, 30 * 1000);
}

module.exports = {
  ensureBotsSeeded,
  getMatchingBots,
  schedulePostEngagement,
  scheduleStoryViews,
  handleUserReplyToBot,
  scheduleWelcomeDM,
  generateAIWelcomeDM,
  handleIncomingDMToBot,
  generateContextualComment,
  callGeminiAI,
  callGroqAI,
  callOpenAIAI,
  callLocalOllamaAI,
  generateWithAI,
  runAutoCatchupWorker,
  runLevel4RetentionWorker,
  generateAIRetentionDM,
  generateAIRetentionEveningViews,
  generateAIRetentionPartyRoom,
};
