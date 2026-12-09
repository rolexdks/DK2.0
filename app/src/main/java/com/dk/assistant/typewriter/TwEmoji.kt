package com.dk.assistant.typewriter

/** इमोजी के खाने + हाल में इस्तेमाल (सिर्फ़ फ़ोन में). Android import नहीं -> JVM test. */
object TwEmoji {
    private fun s(t: String) = t.split(' ').filter { it.isNotEmpty() }

    val CATS: List<Pair<String, List<String>>> = listOf(
        "😀" to s("😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😗 😙 😚 😋 😛 😝 😜 🤪 🤨 🧐 🤓 😎 🥳 😏 😒 😞 😔 😟 😕 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤬 🤯 😳 🥵 🥶 😱 😨 😰 😥 😓 🤗 🤔 🤭 🤫 🤥 😶 😐 😑 😬 🙄 😯 😦 😧 😮 😲 🥱 😴 🤤 😪 😵 🤐 🥴 🤢 🤮 🤧 😷 🤒 🤕 🤑 🤠 😈 👿 👻 💀 🤖 👽 💩"),
        "👍" to s("👍 👎 👌 🤌 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ ✋ 🤚 🖐️ 🖖 👋 👏 🙌 👐 🤲 🙏 🤝 💪 ✍️ 💅 🤳 👀 👁️ 👂 👃 🧠 👶 🧒 👦 👧 🧑 👨 👩 🧓 👴 👵 🙋 🙇 🤦 🤷 💁 🙆 🙅 👮 👷 💂 🧑‍💻 👨‍🍳 👩‍🎓 🧑‍🏫"),
        "❤️" to s("❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 ☮️ 🕉️ ☪️ ✝️ 🔱 🪔 ✨ ⭐ 🌟 💫 🔥 💯 ✅ ❌ ⚠️ ❓ ❗ 💤 💢 💥 💦 🎉 🎊 🎈 🎁 🏆 🥇 🎯"),
        "🐶" to s("🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🦆 🦅 🦉 🐴 🦄 🐝 🦋 🐌 🐞 🐢 🐍 🐙 🐬 🐳 🐟 🐘 🦒 🐄 🐒 🦚 🌸 🌹 🌺 🌻 🌼 🌷 🌱 🌲 🌳 🌴 🍀 🍁 🌈 ☀️ 🌙 ⛅ 🌧️ ⛈️ ❄️ 🌊"),
        "🍕" to s("🍎 🍌 🍉 🍇 🍓 🥭 🍍 🥥 🍅 🥕 🌽 🌶️ 🥔 🧅 🍞 🧀 🥚 🍳 🥞 🍔 🍟 🍕 🌭 🥪 🌮 🍜 🍝 🍛 🍚 🍱 🍣 🍤 🍦 🍰 🎂 🧁 🍫 🍬 🍭 🍩 🍪 ☕ 🍵 🥤 🧃 🥛 🍺"),
        "⚽" to s("⚽ 🏏 🏀 🏈 ⚾ 🎾 🏐 🏓 🏸 🥊 🏋️ 🚴 🏊 🧘 🎮 🎲 🎧 🎤 🎬 🎨 🎸 🎹 🥁 📚 ✏️ 📱 💻 ⌚ 📷 📞 💡 🔋 💰 💳 📈 📌 📎 ✂️ 🔒 🔑 🛒 🚗 🚕 🚌 🚆 ✈️ 🚀 🛵 🏍️ 🏠 🏢 🏥 🏫 🛕 🕌 ⛪ 🗺️ 🇮🇳"),
    )

    /** हाल में: नया आगे, दोहराव नहीं, [MAX_RECENT] तक */
    fun pushRecent(recent: List<String>, e: String): List<String> = (listOf(e) + recent.filter { it != e }).take(MAX_RECENT)

    fun parseRecent(s: String?): List<String> = s.orEmpty().split(' ').filter { it.isNotEmpty() }.take(MAX_RECENT)

    const val MAX_RECENT = 32
}
