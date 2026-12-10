package com.microtag.rules

/**
 * Everyday words for Material Symbols, so a person can look for "money" or "parcel" instead of knowing that the icons are
 * called "payments" and "local_shipping". Pure Kotlin, offline, instant: a few hundred bytes per icon, no model to ship.
 * Only names are listed; the pictures are still downloaded when one is chosen (see [MaterialIcons]).
 */
object MaterialIconIndex {
    data class Entry(val name: String, val words: String) {
        val label: String get() = name.replace('_', ' ')
        internal val tokens: List<String> by lazy { (name.split('_') + words.split(' ')).filter { it.length > 1 }.map { it.lowercase() }.distinct() }
    }

    private val RAW = """
bolt|power fast energy lightning charge quick
notifications|alert bell reminder ring
notifications_active|ringing reminder alarm bell
notification_important|urgent important alert
priority_high|urgent important exclamation
mail|email message inbox letter
inbox|messages mail
drafts|opened mail letter
send|message post
reply|answer respond
chat|message talk conversation sms text
forum|group chat discussion
call|phone ring telephone dial
videocam|video camera call meeting
mic|microphone voice record
shopping_cart|cart buy order store shop
sell|sale discount offer price tag
local_offer|offer deal coupon discount
redeem|gift reward offer coupon
loyalty|points rewards loyalty
local_shipping|delivery parcel courier package truck shipping
package_2|parcel box delivery order package
luggage|bag baggage trip travel
flight|plane airline travel trip airport boarding
hotel|stay room booking night
confirmation_number|ticket booking pass
qr_code|scan code ticket barcode
directions_car|car drive ride cab taxi uber trip
directions_bus|bus transit commute
train|railway metro rail station
two_wheeler|bike scooter motorcycle ride
directions_bike|cycle cycling bicycle
directions_run|run running jog workout exercise
directions_walk|walk steps walking
fitness_center|gym workout exercise weights
pool|swim swimming
sports_soccer|football soccer match
sports_cricket|cricket match bat
sports_basketball|basketball match
sports_tennis|tennis match
emoji_events|trophy win winner award
military_tech|medal achievement badge
sports_esports|game gaming controller play
videogame_asset|game gaming console
ev_station|charging electric station
local_gas_station|fuel petrol diesel pump
local_parking|parking car park
map|location place route
location_on|pin place address location
navigation|direction navigate route
near_me|nearby location
my_location|gps location
restaurant|food meal dinner eat order dining
restaurant_menu|menu food
lunch_dining|lunch burger food
fastfood|burger snack takeaway delivery food
bakery_dining|bread bakery
local_cafe|coffee tea cafe drink
liquor|drink bar alcohol
nightlife|party night club
payments|money pay payment cash
credit_card|card bank debit credit
account_balance|bank account balance
savings|savings piggy money
local_atm|atm cash withdraw
currency_rupee|rupee money inr
attach_money|dollar money cash
receipt_long|bill invoice receipt statement
trending_up|stock market growth up rise
trending_down|stock market down fall drop
show_chart|graph stock chart
key|password otp code login
password|otp code pin passcode
lock|secure private locked
shield|security safe protection vpn
vpn_key|vpn key access
security|safety protection
verified|verified trusted official
gpp_good|secure protected
fingerprint|biometric login touch
face|face unlock person
wifi|internet network connection wireless
signal_cellular_alt|mobile data signal network
bluetooth|device pair headphones wireless
router|wifi router internet
battery_full|battery power charge charging
power|plug charger electric
power_settings_new|power off switch
usb|cable plugged connected
cloud|weather storage sync online
cloud_upload|backup upload
cloud_download|download file
download|save get install
upload|send share
sync|refresh update
update|updating new version
wb_sunny|sun weather day sunny clear
bedtime|sleep night moon
thunderstorm|storm lightning weather
rainy|rain weather shower
ac_unit|cold snow ice freezing
air|wind air breeze
water_drop|water rain humidity drop
thermostat|temperature heat hot
alarm|clock wake alert morning
alarm_on|alarm set wake
timer|countdown stopwatch time left
schedule|time clock
more_time|extra time extend
hourglass_empty|waiting wait
pending_actions|pending waiting scheduled
event|calendar date meeting appointment
calendar_month|calendar month date
task_alt|task done complete
checklist|todo list tasks
assignment|task form homework
check_circle|done success complete ok confirmed
cancel|cancel stop
block|blocked denied
warning|caution alert risk danger
error|problem fail failed wrong
report|spam report abuse
info|about details information
help|question support
sos|help emergency
emergency|sos emergency urgent
local_hospital|hospital doctor emergency clinic
local_pharmacy|pharmacy chemist medicine
medication|medicine pill tablet dose
vaccines|vaccine injection health
monitor_heart|heart rate health pulse
healing|health care recovery
local_police|police
local_fire_department|fire flame
pets|dog cat pet animal
child_care|baby kid child
cake|birthday party
celebration|party event congrats
star|favourite rating important
favorite|heart like love
thumb_up|like approve
mood|happy smile
person|account profile user
account_circle|account profile
group|people friends team
person_add|follow new friend request
badge|id card identity
contact_page|contact
home|house
work|job office briefcase
school|study class college lecture
menu_book|book read reading
bookmark|saved reading
newspaper|news article headlines
article|news post story
rss_feed|feed subscribe
lightbulb|idea tip
music_note|song music track playing
library_music|album playlist songs music
headphones|audio listen music
podcasts|podcast audio show
speaker|audio sound
volume_up|sound loud
volume_off|mute silent
vibration|buzz vibrate
movie|film video cinema
smart_display|video youtube watch stream
theater_comedy|show theatre
tv|television
photo_camera|photo picture camera
phone_android|phone mobile
watch|smartwatch wearable
laptop|computer
keyboard|type typing
folder|files
description|document file paper
print|printer printing
scanner|scan
share|send
link|link url
open_in_new|open link
public|world web internet
language|translate web language
translate|language translate
search|find look
visibility|view seen
visibility_off|hidden
tune|settings adjust
settings|gear setting
build|fix repair tool
construction|work in progress maintenance
bug_report|bug issue
code|developer program
terminal|command developer
memory|chip cpu ram
storage|disk space
speed|speed fast
history|past recent
restart_alt|restart
logout|sign out
login|sign in
add_circle|add new
remove_circle|remove
delete|remove trash bin
edit|write change
archive|saved
flag|report flag
sensors|sensor
""".trim()

    val ALL: List<Entry> = RAW.lines().mapNotNull { l ->
        val i = l.indexOf('|'); if (i <= 0) null else Entry(l.substring(0, i).trim(), l.substring(i + 1).trim())
    }

    /** "shipping" and "ship", "parcels" and "parcel" are the same word here. */
    private fun stem(w: String) = if (w.length > 4 && w.endsWith("s") && !w.endsWith("ss")) w.dropLast(1) else w
    private fun words(s: String) = s.lowercase().split(Regex("[^a-z]+")).filter { it.length > 1 }.map(::stem)

    private fun scoreWord(e: Entry, w: String): Int {
        if (e.name == w) return 6
        var best = 0
        for (t in e.tokens) {
            val ts = stem(t)
            best = maxOf(best, when {
                ts == w -> 4
                w.length >= 3 && ts.startsWith(w) -> 3
                w.length >= 4 && ts.length >= 4 && w.startsWith(ts) -> 2
                w.length >= 3 && ts.contains(w) -> 1
                else -> 0
            })
        }
        return best
    }

    /** Icons for what a person typed, in plain words. Every word has to match something. */
    fun search(query: String): List<Entry> {
        val q = words(query)
        if (q.isEmpty()) return emptyList()
        return ALL.map { e -> e to q.map { scoreWord(e, it) } }
            .filter { (_, s) -> s.all { it > 0 } }
            .sortedByDescending { (_, s) -> s.sum() }.map { it.first }
    }

    /**
     * Icons that fit a notification, best first: its app, its package name and its words against each icon's words.
     * The package matters ("pixelambientmusic" is about music) so it is searched as one string for whole tag words.
     */
    fun suggest(appLabel: String, pkg: String, title: String, text: String, limit: Int = 6): List<Entry> {
        val body = words("$title $text")
        val app = words(appLabel)
        val pkgLow = pkg.lowercase()
        return ALL.map { e ->
            var s = 0
            for (t in e.tokens) {
                val ts = stem(t)
                if (ts.length >= 4 && pkgLow.contains(ts)) s += 3
                if (body.any { it == ts || (ts.length >= 5 && it.startsWith(ts)) }) s += 2
                if (app.any { it == ts }) s += 3
            }
            e to s
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
    }
}
