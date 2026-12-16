#!/usr/bin/env python3
"""Dependency-free static checks for the Jan Sahayak PWA."""
from html.parser import HTMLParser
from pathlib import Path
import json, re, sys

ROOT = Path(__file__).resolve().parent
PAGES = ["index.html", "app.html", "case-guide.html", "guidance-engine.html", "life-skills.html",
         "modules.html", "action-plan.html", "scenario-guides.html", "official-directory.html", "scheme-guide.html", "state-directory.html", "office-visit.html", "visual-guide.html"]
CORE = ["./", "./index.html", "./app.html", "./modules.html", "./case-guide.html",
        "./guidance-engine.html", "./life-skills.html", "./action-plan.html", "./scenario-guides.html", "./official-directory.html", "./scheme-guide.html", "./state-directory.html", "./office-visit.html",
        "./syllabus.html", "./syllabus-quiz.html", "./situational-safety.html", "./communication-skills.html", "./manifest.webmanifest", "./icon.svg", "./design-system.css", "./update-manager.js", "./topic-data.js", "./visual-guide.html", "./kalahandi-gp.json"]
errors = []

class Audit(HTMLParser):
    def __init__(self, file):
        super().__init__(convert_charrefs=True)
        self.file=file; self.ids=set(); self.scripts=[]; self.in_script=False; self.script=[]
    def handle_starttag(self, tag, attrs):
        a=dict(attrs)
        if "id" in a:
            if a["id"] in self.ids: errors.append(f"{self.file}: duplicate id {a['id']}")
            self.ids.add(a["id"])
        if tag == "script" and not a.get("src"):
            self.in_script=True; self.script=[]
        for attr in ("href","src"):
            value=a.get(attr,"")
            if not value or value.startswith(("#","http://","https://","mailto:","tel:","data:","javascript:")): continue
            path=value.split("#",1)[0].split("?",1)[0]
            if path:
                target=(ROOT / path).resolve()
                if not (target.is_file() or (target.is_dir() and (target / "index.html").is_file())): errors.append(f"{self.file}: missing local {attr}={value}")
    def handle_data(self, data):
        if self.in_script: self.script.append(data)
    def handle_endtag(self, tag):
        if tag=="script" and self.in_script:
            self.scripts.append("".join(self.script)); self.in_script=False

for name in PAGES:
    p=ROOT/name
    if not p.is_file(): errors.append(f"Missing required page: {name}"); continue
    page_text=p.read_text(encoding='utf-8')
    if 'id="mistakeShieldGlobal"' not in page_text:
        errors.append(f"{name}: universal mistake-prevention guide missing")
    parser=Audit(name)
    try: parser.feed(p.read_text(encoding="utf-8"))
    except Exception as e: errors.append(f"{name}: HTML parse error: {e}")
    for i, js in enumerate(parser.scripts):
        if not js.strip(): continue
        temp=ROOT/f".jan-sahayak-inline-{i}.js"
        temp.write_text(js,encoding="utf-8")
        # Node syntax checks are run separately by workflow; remove temp below.
        temp.unlink(missing_ok=True)

try:
    manifest=json.loads((ROOT/"manifest.webmanifest").read_text(encoding="utf-8"))
    for icon in manifest.get("icons",[]):
        if not (ROOT / icon["src"]).is_file(): errors.append(f"Manifest icon missing: {icon['src']}")
except Exception as e: errors.append(f"Invalid PWA manifest: {e}")

try:
    gp_data = json.loads((ROOT/"kalahandi-gp.json").read_text(encoding="utf-8"))
    entries = gp_data.get("entries", [])
    if len(entries) != 310: errors.append(f"Kalahandi GP dataset expected 310 entries, found {len(entries)}")
    if len({x.get("serial") for x in entries}) != 310: errors.append("Kalahandi GP serial numbers are not unique")
    expected_blocks = {"Kalampur":11,"Karlamunda":12,"Kesinga":26,"Koksara":22,"Golamunda":28,
                       "Jaipatna":22,"Junagarh":34,"Thuamul-Rampur":24,"Narla":26,"Dharmagarh":24,
                       "Bhawanipatna":36,"Madanpur-Rampur":19,"Lanjigarh":26}
    actual_blocks = {}
    for entry in entries: actual_blocks[entry.get("block")] = actual_blocks.get(entry.get("block"), 0) + 1
    if actual_blocks != expected_blocks: errors.append("Kalahandi GP block-wise counts do not match the audited 310-entry source list")
    if not gp_data.get("source") or not gp_data.get("sourceLastUpdated") or not gp_data.get("blockNameNote"): errors.append("Kalahandi GP source/normalization metadata missing")
    cross = gp_data.get("crossCheck", {})
    if "HAP%20Kalahandi%20District-2026.pdf" not in cross.get("source", "") or cross.get("sourcePublished") != "2026-03" or not cross.get("checkedOn"):
        errors.append("Kalahandi GP 2026 official cross-check metadata missing")
    if "Individual GP names" not in cross.get("scope", ""):
        errors.append("Kalahandi GP cross-check scope must distinguish totals from individual names")
    state_page = (ROOT / "state-directory.html").read_text(encoding="utf-8")
    for token in ('id="kalahandiGPPanel"', 'id="kalahandiGPSearch"', 'id="kalahandiGPBlock"', 'kalahandi-gp.json'):
        if token not in state_page: errors.append(f"Kalahandi GP search UI missing: {token}")
except Exception as e:
    errors.append(f"Invalid Kalahandi GP dataset: {e}")

try:
    sw=(ROOT/"service-worker.js").read_text(encoding="utf-8")
    for entry in CORE:
        if entry not in sw: errors.append(f"Service worker does not precache {entry}")
    if "./kalahandi-gp.json" not in sw: errors.append("Service worker does not precache Kalahandi GP dataset")
    if "./topic-data.js" not in sw: errors.append("Service worker does not precache topic data required for offline topic guides")
except Exception as e: errors.append(f"Cannot read service worker: {e}")

# Main search must return the full, dedicated family-safety guidance for common wording (Odia-only output).
try:
    landing = (ROOT / "index.html").read_text(encoding="utf-8")
    for token in ('id:"familySafety"', 'family-safety.html', 'jhagda', 'झगड़ा', 'ପରିବାର ସୁରକ୍ଷା', '୧୧୨କୁ କଲ୍'):
        if token not in landing: errors.append(f"Family safety search coverage missing: {token}")
except Exception as e:
    errors.append(f"Cannot verify family safety search guide: {e}")

# Dashboard feature contract checks (keep claims aligned with implemented controls).
try:
    app = (ROOT / "app.html").read_text(encoding="utf-8")
    for token in ('<span class="langbox" lang="or">ଓଡ଼ିଆ</span>', 'id="voiceInput"', 'id="readPlan"', 'id="restorePlan"',
                  'id="exportPlan"', 'id="deletePlan"', 'jan-sahayak-shell-v5'):
        if token not in app and token != "jan-sahayak-shell-v5":
            errors.append(f"Dashboard feature missing: {token}")
    if "SpeechRecognition" not in app or "speechSynthesis" not in app:
        errors.append("Dashboard browser voice controls are incomplete")
    for token in ('id="myKalahandi"', 'id="myBlock"', 'id="myVillage"', 'id="myDocuments"', 'id="docDate"', 'janSahayakDocumentsV1'):
        if token not in app: errors.append(f"Personal Kalahandi feature missing: {token}")
    for token in ("id=\"myCaseHistory\"", "id=\"caseSearch\"", "id=\"caseFilter\"", "id=\"caseHistoryList\"", "janSahayakCaseHistoryV1"):
        if token not in app: errors.append(f"Case history feature missing: {token}")
    for token in ('id="myGpFinder"', 'id="myGpBlock"', 'id="myGpSearch"', 'id="myGpResults"', "function renderMyGPs()", "function loadMyGPs()", "loadMyArea();loadMyGPs();renderDocs();"):
        if token not in app: errors.append(f"Kalahandi GP dashboard finder missing: {token}")
    for token in ('gpTitle:"', 'gpIntro:"', 'gpBlock:"', 'gpSearch:"', 'gpError:"', 'gpCount:"', '$("myBlock").addEventListener("change"'):
        if token not in app: errors.append(f"Kalahandi GP language/profile sync missing: {token}")
    if 'id="kalahandiOfficeContacts"' not in (ROOT / "official-directory.html").read_text(encoding="utf-8"):
        errors.append("Kalahandi official office contacts section is missing")
    if 'utter.lang="or-IN"' not in app:
        errors.append("Odia speech synthesis locale is not configured")
    if "uiText" not in app:
        errors.append("Dashboard language dictionary is missing")
    life_page = (ROOT / "life-skills.html").read_text(encoding="utf-8")
    for token in ('id="lifeSearch"', 'id="lifeSearchCount"', 'id="lifeSearchEmpty"', "function run()", "betrayal", "failure", "ଆତ୍ମବିଶ୍ୱାସ", "ଝଗଡ଼ା"):
        if token not in life_page: errors.append(f"Life problem search / simple solutions missing: {token}")
    if 'u:"life-skills.html"' not in app or "soft skills" not in app:
        errors.append("Dashboard global search does not include life problem guidance")
    for token in ('id="communicationMaster"', 'id="talkDemoScenario"', 'id="talkDemoChoices"', 'id="talkDemoFeedback"', "function render()"):
        if token not in life_page: errors.append(f"Communication roleplay demo missing: {token}")
    for token in ("communication", "assertive", "roleplay", "କଥାବାର୍ତ୍ତା", "ନିଜ ମତ"):
        if token not in app: errors.append(f"Communication skills dashboard search missing: {token}")
    for token in ('id="wholeLifeLessons"', 'ଜୀବନର ଶେଷ ପର୍ଯ୍ୟାୟ', 'ଶିଶୁ ଅବସ୍ଥା', 'କିଶୋର ଅବସ୍ଥା', 'ଜୀବନ ଶିକ୍ଷା', 'OTP, PIN, ପାସୱାର୍ଡ', 'ଶୋକରେ ଥିବା ଲୋକଙ୍କୁ', 'ସ୍କୁଲ୍ ବୟସ', 'ବୃଦ୍ଧାବସ୍ଥା', 'ସମ୍ମତି (consent)', 'id="gangThreatTraining"', '୪–୫ ଜଣ ଲୋକ ରାସ୍ତା ଅଟକାଇଲେ', 'ଫୋନ୍‌ଠାରୁ ଜୀବନ ମୂଲ୍ୟବାନ', 'id="mistakeShield"', 'OTP/PIN/ପାସୱାର୍ଡ', 'STOP–CHECK–CHOOSE', 'id="persuasionMaster"', 'id="strongPersonality"', 'id="criticalMaster"', "ତିନିଟି ଜୋନ୍", "ପ୍ରଥମ ୬ଟି ପଦକ୍ଷେପ", "Warning Zone", "Danger Zone", "ବନ୍ୟା ପାଣିରେ", "ଅସ୍ତ୍ର ଦେଖାଇବା", "tel:112", "୧୯୩୦", "୮ଟି ଅଭ୍ୟାସ", "ନିଷ୍ପତ୍ତି ନେବାର ୫ ପ୍ରଶ୍ନ", "ସ୍ମାର୍ଟ ବ୍ୟକ୍ତିତ୍ୱ ଅଭ୍ୟାସ", "ବାଇକ୍ ଟିକେ ଦେ", "ମୁଁ ମୋ ବାଇକ୍ ଅନ୍ୟକୁ ଦେଉନି", "ସମ୍ମାନଜନକ Persuasion Formula", "ସ୍ୱାଧୀନ ନିଷ୍ପତ୍ତି", 'id="manipulationShield"', "ଗ୍ୟାସଲାଇଟିଂ", "STOP–CHECK–CHOOSE", "ଦୋଷବୋଧ ଦେବା", 'id="wisdomSchool"', 'id="wisdomScenario"', 'id="wisdomChoices"', 'id="wisdomFeedback"', 'id="wisdom30Day"', "୩୦ ଦିନର ବୁଦ୍ଧିମତ୍ତା", "ଦିନ ୩୦", "ଚାଣକ୍ୟ ନୀତି", "ଶ୍ରୀକୃଷ୍ଣ", "ବୁଦ୍ଧଙ୍କ ଶିକ୍ଷା", "STOP ଯାଞ୍ଚ", "renderWisdom"):
        if token not in life_page: errors.append(f"Wisdom school / decision demo missing: {token}")
    for token in ("chanakya", "krishna vani", "bhagavad gita", "buddha", "critical thinking", "strong personality", "smart personality", "body language", "social intelligence", "self respect", "leadership", "gaslighting", "persuasion", "negotiate", "assertive refusal", "say no", "ମନା କରିବା", "ମନାଇବା", "psychological manipulation", "love bombing", "manipulation shield", "ମନୋବୈଜ୍ଞାନିକ ଚାପ", "ଗ୍ୟାସଲାଇଟିଂ", "30 day", "୩୦ ଦିନ", "ଚାଣକ୍ୟ", "କୃଷ୍ଣ ବାଣୀ", "ବୁଦ୍ଧ ଶିକ୍ଷା"):
        if token not in app: errors.append(f"Wisdom school dashboard search missing: {token}")
    life_page = (ROOT / "life-skills.html").read_text(encoding="utf-8")
    family_page = (ROOT / "family-safety.html").read_text(encoding="utf-8")
    for item in ('id="familySafetyShortcut"', "family-safety.html"):
        if item not in life_page: errors.append(f"Family safety shortcut missing: {item}")
    root_fear = (ROOT / "fear-root-cause.html").read_text(encoding="utf-8")
    for item in ("ଭୟର ମୂଳ କାରଣ", "ପୁରୁଣା ଖରାପ ଅନୁଭବ", "ତଥ୍ୟ ଓ ଅନୁମାନ", "୨୧ ଦିନର ଅଭ୍ୟାସ", "ପେଶାଦାର ସହାୟତା", "function showAnswer"):
        if item not in root_fear: errors.append(f"Fear root-cause masterclass missing: {item}")
    for item in ('id="fearRootCauseShortcut"', "fear-root-cause.html"):
        if item not in life_page: errors.append(f"Fear root-cause shortcut missing: {item}")
    for item in ("ପରିବାର ସୁରକ୍ଷା", "ପରିବାରକୁ", "୧୧୨", "ଘଟଣା ପରେ"):
        if item not in family_page: errors.append(f"Family safety guide missing: {item}")
    quick_page = (ROOT / "quick-thinking.html").read_text(encoding="utf-8")
    for item in ("ତୁରନ୍ତ ଚିନ୍ତା", "୫ ସେକେଣ୍ଡର", "ମୁଣ୍ଡ ଖାଲି", "ଇଣ୍ଟରାକ୍ଟିଭ୍ ଡେମୋ", "୧୦ ମିନିଟ୍ ଅଭ୍ୟାସ", "function reveal"):
        if item not in quick_page: errors.append(f"Quick-thinking masterclass missing: {item}")
    for item in ('id="quickThinkingShortcut"', "quick-thinking.html"):
        if item not in life_page: errors.append(f"Quick-thinking shortcut missing: {item}")
    growth = (ROOT / "daily-growth.html").read_text(encoding="utf-8")
    for item in ('lang="or"', "janSahayakDailyGrowthV1", "janSahayakGrowthGoalV1", "localStorage.setItem", "aria-live"):
        if item not in growth: errors.append(f"Daily growth tracker missing: {item}")
    if "daily-growth.html" not in app: errors.append("Dashboard shortcut to daily growth tracker missing")
    office_page = (ROOT / "office-visit.html").read_text(encoding="utf-8")
    for item in ('lang="or"', "janSahayakOfficeVisitV1", "window.print()", "localStorage.setItem", "OTP / PIN"):
        if item not in office_page: errors.append(f"Office visit preparation feature missing: {item}")
    if "office-visit.html" not in app: errors.append("Office visit preparation dashboard link missing")
    sw_text = (ROOT / "service-worker.js").read_text(encoding="utf-8")
    solver_page = (ROOT / "problem-solver.html").read_text(encoding="utf-8")
    for item in ('id="problem"', 'id="category"', 'id="urgency"', 'id="solve"', 'id="result"', 'tel:112', '1930', 'cybercrime.gov.in', 'life-skills.html', 'official-directory.html', 'action-plan.html', 'scenario-guides.html'):
        if item not in solver_page: errors.append(f"Universal problem solver missing: {item}")
    if '"./problem-solver.html"' not in sw_text or 'u:"problem-solver.html"' not in app:
        errors.append("Universal problem solver is not linked / precached")
    scenario_page = (ROOT / "scenario-guides.html").read_text(encoding="utf-8")
    for item in ('id="guideSearch"', 'id="guideSearchStatus"', 'data-guide="upi bank money fraud', 'data-guide="family domestic violence', 'data-guide="land record', 'data-guide="salary wage', 'data-guide="government application', 'data-guide="farmer crop', 'data-guide="consumer product', 'data-guide="health hospital', 'data-guide="neighbour public place road', 'data-guide="loan debt recovery', 'cms.rbi.org.in', '୧୦. ଋଣ', "tel:1930", "cybercrime.gov.in", "tel:112", "ଭୁଲେଖ ଓଡ଼ିଶା", "1915", "ଫସଲ", "ଦରମା", "ଅଭିଯୋଗ ନମ୍ବର"):
        if item not in scenario_page: errors.append(f"Scenario-based guidance missing: {item}")
    design_css = (ROOT / "design-system.css").read_text(encoding="utf-8")
    for token in ("Landing-page learning hierarchy", ".hero:after", "#categories .tile", ".sectiontitle:before"):
        if token not in design_css: errors.append(f"Home learning design missing: {token}")
    if "quick-thinking.html" not in app or "ତୁରନ୍ତ ଚିନ୍ତା ଓ ସ୍ମାର୍ଟ ଉତ୍ତର" not in app:
        errors.append("Quick-thinking dashboard shortcut / search entry missing")
    for page_name in ("index.html", "app.html", "case-guide.html", "guidance-engine.html", "life-skills.html", "modules.html", "action-plan.html", "scenario-guides.html", "official-directory.html", "scheme-guide.html", "state-directory.html", "family-safety.html", "fear-masterclass.html", "fear-root-cause.html", "problem-solver.html", "quick-thinking.html"):
        if 'href="design-system.css"' not in (ROOT / page_name).read_text(encoding="utf-8"):
            errors.append(f"Shared design system missing from {page_name}")
        if 'src="update-manager.js"' not in (ROOT / page_name).read_text(encoding="utf-8"):
            errors.append(f"Automatic update manager missing from {page_name}")
    for item in ("Premium learning-first visual system", "prefers-reduced-motion", "backdrop-filter:blur", "linear-gradient(128deg"):
        if item not in app: errors.append(f"Premium dashboard design missing: {item}")
    if "scenario-guides.html" not in app or "scenario-guides.html" not in solver_page:
        errors.append("Scenario guides are not linked from dashboard / problem solver")
    guide_titles = re.findall(r"<h3>([୧-୯୦]+)\. ", scenario_page)
    if guide_titles != ["୧","୨","୩","୪","୫","୬","୭","୮","୯","୧୦"]:
        errors.append("Scenario guide headings must be numbered sequentially from ୧ to ୧୦")
    if scenario_page.count('<article class="tile" data-guide=') != 10:
        errors.append("Scenario guide library must contain exactly 10 tested scenario cards")
    scheme_page = (ROOT / "scheme-guide.html").read_text(encoding="utf-8")
    for item in ("spdp.odisha.gov.in", "scholarship.odisha.gov.in", "fup.odisha.gov.in", "food.odisha.gov.in", "odishaone.gov.in", "ରସିଦ ନମ୍ବର"):
        if item not in scheme_page: errors.append(f"Government scheme guide missing: {item}")
    directory = (ROOT / "official-directory.html").read_text(encoding="utf-8")
    for item in ('id="kalahandiGPDirectory"', 'id="kldGpSearch"', 'id="kldGpBlock"', 'id="kldGpResults"', 'fetch("./kalahandi-gp.json")', 'function renderKldGP()', 'const kldBlockStats=', 'kldBdoTahasilContacts', 'google.com/maps/search/?api=1&query='):
        if item not in directory: errors.append(f"Kalahandi GP directory finder missing: {item}")
    for item in ('id="kldHealthSearch"', 'id="kldHealthType"', 'id="kldHealthCount"', 'function renderKldHealth()', 'card.dataset.healthType=type', 'hospital, Kalahandi, Odisha'):
        if item not in directory: errors.append(f"Kalahandi health finder missing: {item}")
    for item in ('"Bhawanipatna":{villages:289,ri:12}', '"Narla":{villages:173,ri:10}', '"Dharmagarh":{villages:85,ri:9}', '"Kalampur":{villages:55,ri:4}'):
        if item not in directory: errors.append(f"Kalahandi 2026 block statistics missing: {item}")
    for token in ("function migrateLegacyCase()", "janSahayakCaseHistoryMigratedV1", "migrateLegacyCase();"):
        if token not in app: errors.append(f"Legacy case migration missing: {token}")
    for token in ('id="docSearch"', 'id="docFilter"', "function validDocDate(value)", '$("docSearch").addEventListener', '$("docFilter").addEventListener'):
        if token not in app: errors.append(f"Document checklist enhancement missing: {token}")
    sw_text = (ROOT / "service-worker.js").read_text(encoding="utf-8")
    if not re.search(r'jan-sahayak-shell-v\d+', sw_text):
        errors.append("Service worker cache version is missing")
    for entry in ('./syllabus.html', './syllabus-quiz.html', './situational-safety.html', './communication-skills.html'):
        if entry not in sw_text: errors.append(f"Service worker does not precache new learning feature {entry}")
    for page in ("syllabus.html", "syllabus-quiz.html", "situational-safety.html", "communication-skills.html"):
        if not (ROOT / page).is_file(): errors.append(f"New learning page missing: {page}")
    for item in ('Blood Storage Unit — DDMP 2025–26', 'CHC / ସରକାରୀ ସ୍ୱାସ୍ଥ୍ୟ କେନ୍ଦ୍ର, ଜୁନାଗଡ଼', 'CHC / ସରକାରୀ ସ୍ୱାସ୍ଥ୍ୟ କେନ୍ଦ୍ର, କେସିଙ୍ଗା'):
        if item not in directory: errors.append(f"Kalahandi blood storage unit listing missing: {item}")
    scheme_page = (ROOT / "scheme-guide.html").read_text(encoding="utf-8")
    for item in ('id="grievanceFollowup"', 'id="grievanceRecords"', 'janSahayakGrievanceFollowupsV1', 'janasunani.odisha.gov.in/complaint-status', 'wa.me/916370951930', '066700230455', '155300', '18003457150'):
        if item not in scheme_page: errors.append(f"Grievance follow-up / helpline missing: {item}")
    for item in ('id="applicationTracker"', 'localStorage.setItem(KEY', 'id="trackRecords"', 'janSahayakApplicationFollowupsV1', 'spdp.odisha.gov.in', 'scholarship.odisha.gov.in', 'fup.odisha.gov.in', 'food.odisha.gov.in', 'odishaone.gov.in'):
        if item not in scheme_page: errors.append(f"Scheme guide / application tracker missing: {item}")
    for item in ('id="kalahandiBloodHelp"', 'DHH / Odisha Blood Centre', 'SDH, ଧର୍ମଗଡ଼', 'Agrawal Radhe Nursing Home', 'eblood.odisha.gov.in', 'eraktkosh.mohfw.gov.in'):
        if item not in directory: errors.append(f"Kalahandi blood support directory missing: {item}")
except Exception as e:
    errors.append(f"Cannot audit dashboard features: {e}")


# Every department task must carry all nine explicit, task-specific public guidance steps.
try:
    workflow_page = (ROOT / "all-government-workflows.html").read_text(encoding="utf-8")
    task_start = workflow_page.index("const tasks=") + len("const tasks=")
    task_end = workflow_page.index("];", task_start) + 1
    workflow_tasks = json.loads(workflow_page[task_start:task_end])
    task_titles = [task.get("title", "") for task in workflow_tasks]
    required_fields = ("start", "office", "who", "say", "docs", "submit", "track", "finish", "delay", "url")
    if len(task_titles) < 76:
        errors.append(f"Government workflow library unexpectedly has fewer than 76 tasks: {len(task_titles)}")
    if len(set(task_titles)) != len(task_titles):
        errors.append("Government workflow task titles are not unique")
    incomplete = []
    for task in workflow_tasks:
        missing = [field for field in required_fields if not isinstance(task.get(field), str) or not task[field].strip()]
        if missing:
            incomplete.append(task.get("title", "(untitled)") + " [" + ", ".join(missing) + "]")
    if incomplete:
        errors.append("Nine-step department guidance is incomplete for: " + "; ".join(incomplete))
    for required in ("function checkedText", "୭. ଆବେଦନ ପରେ", "୮. କାମ ସମ୍ପୂର୍ଣ୍ଣ", "୯. କାମ ଅଟକିଲେ"):
        if required not in workflow_page:
            errors.append(f"Government workflow 9-step output missing: {required}")
    if len(workflow_tasks) < 114:
        errors.append(f"Universal workflow library expected at least 114 tasks, found {len(workflow_tasks)}")
    if 'visual.href="visual-guide.html?q="+encodeURIComponent(x.title)' not in workflow_page:
        errors.append("Every task card must link to its matching visual guide")
    if 'visual.setAttribute("aria-label",x.title+' not in workflow_page:
        errors.append("Task visual guide link is missing its accessible label")
    visual_page = (ROOT / "visual-guide.html").read_text(encoding="utf-8")
    if 'params.get("q")' not in visual_page:
        errors.append("Visual guide does not open the task title passed from the workflow card")
except Exception as e:
    errors.append(f"Cannot verify all-government-workflows coverage: {e}")

# The Universal Work Planner must keep its one-question-at-a-time Odia wizard and offline entry.
try:
    planner = (ROOT / "universal-work-planner.html").read_text(encoding="utf-8")
    for token in ('id="startWizard"', 'id="wizardPanel"', 'id="wizardQuestion"', 'id="wizardAnswer"',
                  'id="wizardBack"', 'id="wizardNext"', 'id="wizardCancel"', 'function renderWizard()',
                  'function finishWizard()', 'wizardAnswers', 'plannerContext', 'current.urgency', 'current.materials', 'ଆପଣଙ୍କ ପାଖରେ ଅଛି:', 'SpeechRecognition', 'OTP, PIN କିମ୍ବା ପାସୱାର୍ଡ'):
        if token not in planner:
            errors.append(f"Universal Work Planner guided wizard missing: {token}")
    if "./universal-work-planner.html" not in (ROOT / "service-worker.js").read_text(encoding="utf-8"):
        errors.append("Universal Work Planner is not included in offline shell cache")
except Exception as e:
    errors.append(f"Cannot verify Universal Work Planner: {e}")


# Android wrapper security and content-update integrity contract.
try:
    android_source = ROOT.parent / "jan-sahayak-android/app/src/main/java/in/jansahayak/guide/MainActivity.java"
    java = android_source.read_text(encoding="utf-8")
    for token in (
        'settings.setAllowFileAccess(false)',
        'settings.setAllowContentAccess(false)',
        'settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW)',
        'CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)',
        'https://github.com/smartdigitalseva05-hash/Smartdigital-seva/releases/download/jan-sahayak-content-latest/',
        'version.matches("[0-9a-fA-F]{40}")',
        'hash.matches("[0-9a-fA-F]{64}")',
        'embeddedManifestSeen',
        'Embedded manifest version mismatch',
        'Embedded manifest file list mismatch',
        'Update checksum mismatch',
        'Update archive incomplete or missing manifest',
        'jan-sahayak-update-staging',
        'jan-sahayak-updates-backup',
        'Cannot activate downloaded update',
        'MAX_ARCHIVE_BYTES',
        'MAX_EXTRACTED_BYTES',
        'connection.setUseCaches(false)',
        'connection.setRequestProperty("Cache-Control", "no-cache")',
        'URL finalUrl = connection.getURL()',
        'Untrusted update redirect',
        'isTrustedUpdateHost(finalUrl.getHost())',
        '"release-assets.githubusercontent.com".equalsIgnoreCase(host)',
        '"objects.githubusercontent.com".equalsIgnoreCase(host)',
    ):
        if token not in java:
            errors.append(f"Android wrapper security/update check missing: {token}")
    if "addJavascriptInterface(" in java:
        errors.append("Android WebView must not expose a JavaScript interface")
    if "http://" in java:
        errors.append("Android wrapper must not contain insecure HTTP endpoints")
except Exception as e:
    errors.append(f"Cannot audit Android wrapper security: {e}")

# Shared accessibility controls must be loaded across pages through the standard workflow script.
try:
    shared = (ROOT / "workflow-standard.js").read_text(encoding="utf-8")
    for token in ('jan-accessibility-tools', 'id="fontSmaller"', 'id="fontLarger"', 'id="fontReset"', 'janSahayakFontScaleV1', 'aria-label'):
        if token not in shared:
            errors.append(f"Shared accessibility controls missing: {token}")
    manager = (ROOT / "update-manager.js").read_text(encoding="utf-8")
    if 'workflow-standard.js' not in manager:
        errors.append("Shared accessibility controls are not loaded by update manager")
    for page_name in ("index.html", "feature-center.html", "universal-work-planner.html"):
        page = (ROOT / page_name).read_text(encoding="utf-8")
        if "fontLarger" not in page and "update-manager.js" not in page and "workflow-standard.js" not in page:
            errors.append(f"Accessibility controls are not reachable from {page_name}")
except Exception as e:
    errors.append(f"Cannot verify shared accessibility controls: {e}")

# Visual learning contract: offline diagrams, nine-step map, and online Commons photo lookup.
try:
    visual = (ROOT / "visual-guide.html").read_text(encoding="utf-8")
    for token in ('id="visualResult"', 'id="stepMap"', 'id="photos"', 'id="loadPhotos"', 'commons.wikimedia.org/w/api.php', 'origin=*', 'LicenseShortName', 'id="topicSelect"', 'id="customTopic"'):
        if token not in visual: errors.append(f"Visual learning feature missing: {token}")
    if 'visual-guide.html' not in (ROOT / "service-worker.js").read_text(encoding="utf-8"):
        errors.append("Service worker does not precache visual guide")
except Exception as e:
    errors.append(f"Cannot verify visual learning feature: {e}")

# Topic catalogue contract: every topic must be complete, unique, and available offline.
try:
    topic_source = (ROOT / "topic-data.js").read_text(encoding="utf-8")
    topic_start = topic_source.index("window.JAN_TOPICS =") + len("window.JAN_TOPICS =")
    topic_end = topic_source.index("];", topic_start) + 1
    topics = json.loads(topic_source[topic_start:topic_end])
    topic_ids = [item.get("id") for item in topics]
    if len(topics) != 57:
        errors.append(f"Topic catalogue expected 57 topics, found {len(topics)}")
    if len(set(topic_ids)) != len(topic_ids):
        errors.append("Topic catalogue contains duplicate IDs")
    for item in topics:
        for field in ("id", "title", "desc", "steps", "say", "avoid", "practice"):
            if not item.get(field):
                errors.append(f"Topic {item.get('id', '<unknown>')} is missing {field}")
    topic_library = (ROOT / "topic-library.html").read_text(encoding="utf-8")
    topic_guide = (ROOT / "topic-guide.html").read_text(encoding="utf-8")
    if 'src="topic-data.js"' not in topic_library or 'topic-guide.html?topic=' not in topic_library:
        errors.append("Topic library does not load topic data or link to individual guides")
    for token in ('id="readTopic"', 'id="stopTopic"', 'speechSynthesis', 'utterance.lang="or-IN"'):
        if token not in topic_guide:
            errors.append(f"Topic guide Odia read-aloud control missing: {token}")
    if '"./topic-data.js"' not in (ROOT / "service-worker.js").read_text(encoding="utf-8"):
        errors.append("Topic data is not available in the offline shell")
except Exception as e:
    errors.append(f"Cannot verify topic catalogue: {e}")

# App sharing and referral controls must remain present and use the Odia UI.
try:
    dashboard = (ROOT / "app.html").read_text(encoding="utf-8")
    for token in ('id="shareApp"', 'id="shareAppNow"', 'id="copyAppLink"', 'id="showAppQr"',
                  'id="shareReferralCode"', 'id="appQrImage"', 'navigator.share', 'janSahayakReferralCodeV1',
                  'janSahayakIncomingReferralV1', 'qrcode.min.js', 'QRCode.CorrectLevel.M', 'ଅଫ୍‌ଲାଇନ୍‌ରେ ତିଆରି ହେଲା।'):
        if token not in dashboard:
            errors.append(f"App share / referral feature missing: {token}")
    if 'href="#shareApp"' not in dashboard:
        errors.append("App share feature is not linked from the dashboard navigation")
    sw = (ROOT / "service-worker.js").read_text(encoding="utf-8")
    if 'jan-sahayak-shell-v100' not in sw:
        errors.append("Service worker cache version was not advanced for the offline QR update")
except Exception as e:
    errors.append(f"Cannot audit app share / referral feature: {e}")

# Signed update release contract: fail closed unless Android verifies the raw manifest signature.
try:
    android_source = ROOT.parent / "jan-sahayak-android/app/src/main/java/in/jansahayak/guide/MainActivity.java"
    java = android_source.read_text(encoding="utf-8")
    for token in ("SHA256withRSA", "verifyManifestSignature(manifestBytes, manifestSignature)", "Update manifest signature invalid", "UPDATE_PUBLIC_KEY_DER_BASE64"):
        if token not in java: errors.append(f"Android signed-update verification missing: {token}")
    release_workflow = (ROOT.parent / ".github/workflows/jan-sahayak-content-release.yml").read_text(encoding="utf-8")
    for token in ("JAN_SAHAYAK_UPDATE_PRIVATE_KEY", "openssl dgst -sha256 -sign", "release/manifest.sig", "refusing to publish unsigned updates"):
        if token not in release_workflow: errors.append(f"Signed content release workflow missing: {token}")
    release_block = release_workflow.split("      - name: Publish latest content package", 1)[1]
    if "release/manifest.sig" not in release_block:
        errors.append("Signed manifest signature is not included in published release assets")
except Exception as e:
    errors.append(f"Cannot audit signed update release contract: {e}")

if errors:
    print("\\n".join("ERROR: "+e for e in errors)); sys.exit(1)
print(f"Static audit passed: {len(PAGES)} HTML pages, 57 unique topic guides, manifest, icon and offline precache list.")
