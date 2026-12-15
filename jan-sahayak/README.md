# Jan Sahayak — Universal Guide (Prototype v0.2)

India-first, Android-first guidance platform for citizens and professionals. This isolated prototype is stored in `jan-sahayak/` on the `jan-sahayak-universal-guide` branch. Existing project files on the default branch are not modified.

## Current prototype
- Responsive mobile-first home screen with department and role categories.
- Starter guides: hospital, bank, block/tehsil, police, students, workplace, legal help, engineering, and public administration.
- Dedicated `case-guide.html`: end-to-end case journey from describing a problem through urgency/safety, identifying the right department or expert, preparing documents, communication, submitting a request, tracking, escalation, verification, and closure.
- Step checklist, notes, progress indicator, local browser save/resume, voice input and text-to-speech where supported.
- Emergency dialer shortcut for India's 112 number.
- Product language requirement: Odia only. Older multilingual selector/demo descriptions are obsolete; audit every screen and remove user-facing Hindi/English language choices before public launch.

## Open locally
Open `index.html` in a modern browser, then select **ସମ୍ପୂର୍ଣ୍ଣ ପଦକ୍ଷେପ ଅନୁସାରେ ମାର୍ଗଦର୍ଶନ ଆରମ୍ଭ କରନ୍ତୁ**। `case-guide.html` କୁ ସିଧାସଳଖ ମଧ୍ୟ ଖୋଲିପାରିବେ। Speech features require browser support and may require HTTPS. Progress is stored in the browser's local storage on that device.

## Added in v0.3 — Smart Guidance Engine
- Added `guidance-engine.html` with question-led branching for hospital, bank, government services, police/safety, education, jobs, legal help, technical issues, and other problems.
- Generates a category-specific action sequence, a ready-to-say communication script, and safety cautions.
- Includes urgent-risk branches for medical/safety/technical risks and a bank-fraud response path (including India cyber-fraud reporting references).
- Users can check off actions, save progress locally, and resume on the same browser/device. The saved data contains only selected categories/answers and checklist state; do not enter secrets or sensitive personal information.
- The home page now links to the new engine.

## Added in v0.4 — Official Help Directory
- Added `official-directory.html` with searchable/filterable links to India.gov.in, UMANG, CPGRAMS, DigiLocker, UIDAI, National Cyber Crime Reporting Portal, National Consumer Helpline, and RTI Online for central ministries/departments.
- Added quick dial links for 112, 1930, 1915, and 1947, with short usage notes and safety warnings.
- The directory is national-level only; it does not yet contain verified state/district/block office addresses, local phone numbers, fees, or service-specific eligibility rules.
- Links were checked against official government sources on 12 December 2026; re-check each portal before use because details can change.

## Important limitations
This is an early prototype, not a complete or production-ready all-departments guide. It does not yet use AI, connect to official case-tracking systems, identify a user's exact local office, or verify state/district-specific rules automatically. Sample content is general information, not medical, legal, engineering, or official advice. Verify rules, fees, contacts, eligibility, and deadlines against official sources before acting. Never enter Aadhaar numbers, OTPs, passwords, bank PINs, or sensitive case details in this demo.

## Next build milestones
1. Improve the case engine with branching questions and domain-specific step sequences (including safe stop/urgent escalation rules).
2. Android shell (PWA/TWA or native wrapper), offline caching, accessibility and low-literacy audio-first UX.
3. Verified India department taxonomy across Union, State, District, local government, regulators, public institutions, and private sectors.
4. State/district-aware official-source registry with citations, last-verified dates, change monitoring, and user reporting.
5. Translation workflow for all 22 Scheduled Languages, reviewed by fluent human translators; then additional world languages.
6. Secure AI question-answer flow with retrieval from approved sources, emergency routing, role-aware guidance, privacy controls, abuse safeguards, and expert-review boundaries.
7. Admin content console, audit trail, privacy-preserving analytics, automated tests, and release pipeline.

## Zero-investment approach
Use open web standards, GitHub, GitHub Pages, browser speech capabilities, and free tiers only where their current limits are suitable. No paid API or subscription is required for this prototype. Store no secrets in client-side code.


## Added in v0.5 — State-wise Help Directory
- Added `state-directory.html` with a selector listing all 28 Indian states and 8 Union Territories.
- Added the first verified state pilot for Odisha: e-District, Odisha One, Odisha citizen e-services, Bhulekh, Odisha Land Revenue, Jana Sunani public grievance, and Sambalpur district quick links.
- The directory clearly marks all other states/UTs as pending rather than inventing or implying verified local coverage. It also states that district/block office contacts, local fees, and eligibility need further verification.
- The home page now links to the state directory.
- Official-source checks for this pilot: Odisha e-District, Odisha One, Odisha state citizen e-services, Sambalpur district quick links, and Government of Odisha public-grievance material. See the official links in the directory itself.


## Added in v0.6 — Odisha district and Sambalpur block pilot
- Extended `state-directory.html` with all 30 Odisha district names, a district selector, and a Sambalpur district information panel.
- Added the 9 Sambalpur block names: Dhankauda, Maneswar, Jujumura, Rengali, Rairakhol, Naktideul, Kuchinda, Bamra, and Jamankira. The district administration confirms 9 blocks; the block-name list is from a Government of Odisha district/block reference.
- Added official Sambalpur district homepage, quick links, and the district helpline numbers published on the district portal.
- Other Odisha districts show a clear pending-verification state and link to the official Odisha district directory. Individual block office addresses/phone numbers, office hours, fees, and application requirements have not been fabricated.
- Sources checked 12 December 2026: Odisha Government district list and administrative-unit directory; Sambalpur district administration homepage and quick links; Government of Odisha district/block reference.


## Added in v0.7 — Sambalpur Block Office Directory
- Added block-specific BDO office contact cards for all 9 Sambalpur blocks, using the live Government of Odisha Panchayati Raj & Drinking Water Department BDO directory as the primary reference.
- Published office phone entries and official NIC email addresses are displayed; the app links directly to the official BDO directory so users can re-check current incumbents and contact details before calling.
- Added Sambalpur district telephone directory links and Odisha RTI office directory lookup for tehsil/revenue office details.
- Personal mobile numbers were intentionally not copied into the app. Phone entries are shown as listed by the department; STD code/extension and current availability must be confirmed on the official source.
- Source checked 12 December 2026: https://panchayat.odisha.gov.in/en/about-us/field-officials/block-development-officers?page=1 ; https://sambalpur.odisha.gov.in/en/directory/telephone-directory ; https://rtiodisha.gov.in/Departments/3


## Added in v0.8 — Sambalpur Tahasil and Revenue Services
- Added a selector for the 9 Sambalpur tahasils and their 3 sub-divisions, based on the current district administration Tahasil List.
- Each tahasil selection links to official Odisha Revenue Online Services, Bhulekh, e-District, Odisha One ORTPSA service timelines, and Sambalpur RTI/office records.
- The interface explicitly marks individual Tahasildar names, direct phone numbers, office addresses, office hours, and document requirements as requiring verification; no stale officer/mobile details have been presented as current.
- Sources checked 12 December 2026: Sambalpur Tahasil List; Odisha Revenue Services mutation procedure; e-District Odisha; Odisha One ORTPSA service list; Sambalpur RTI directory.


## Added in v0.9 — Sambalpur Gram Panchayat and Rural Services
- Added official Sambalpur district links for downloadable Gram Panchayat and Village lists.
- Added the national Local Government Directory (LGD) portal for official local-body codes and current Panchayat/local-government directory lookup.
- Added Odisha Panchayati Raj & Drinking Water Department, MGNREGA, and PMAY-G official portals as rural-service entry points.
- Added simple guidance on whom to approach at the Gram Panchayat/Block level (PEO/Panchayat Secretary for records and routine GP services; BDO office for block-level administration), while distinguishing elected representatives from government staff.
- The district Panchayat/Village lists are currently linked as official downloads; their full contents have not yet been ingested into an in-app searchable database. Individual Sarpanch/PEO contact numbers and GP-wise service details remain pending verification.
- Sources checked 12 December 2026: Sambalpur district Village & Panchayats page; Government of India LGD; Odisha Panchayati Raj & Drinking Water Department; MGNREGA; PMAY-G.


## Added in v1.0 — Searchable Sambalpur Gram Panchayat List
- Transcribed the 138 numbered entries from the official Sambalpur District Panchayat List PDF into an in-page search list; users can search names locally without a paid API.
- Added direct links to the official Panchayat PDF and the Odisha RTI Sambalpur GP-office directory for cross-checking office/block records.
- Important correction: an earlier assistant progress message mentioned 162 Panchayats; that figure was not verified and should not be relied on. The current district Panchayat PDF contains 138 numbered entries, and a Sambalpur district DMF administrative report also states 138 Gram Panchayats. The PDF contains some repeated names, so the app preserves all 138 source entries and warns users to verify block/village mapping instead of assuming each name is unique.
- The search list is name-only at this stage. It does not yet provide complete GP-to-block-to-village mapping, current Sarpanch/PEO names, or verified direct phone numbers. Those remain pending official reconciliation against LGD and district records.
- Sources checked 12 December 2026: https://sambalpur.odisha.gov.in/sites/default/files/2023-07/Panchayat%20List.pdf ; https://rtiodisha.gov.in/Districts/28 ; district DMF administrative report.


## Added in v1.1 — Official Village-to-GP Mapping Lookup
- Added a dedicated in-app help panel explaining how to verify Village → Gram Panchayat → Block → Tahasil → RI Circle using the Sambalpur District Administration's official village-list PDF.
- Added a direct official PDF link and simple browser Find/Search instructions for mobile users.
- Important limitation: the source PDF has not yet been imported into an in-app searchable village database. The app clearly discloses this and advises confirmation with the local Gram Panchayat office. No unverified village/GP relationships have been invented.
- Source: https://sambalpur.odisha.gov.in/sites/default/files/2023-08/village%20list.pdf (official Sambalpur district village list; columns include Village, GP Name, Block Name, Tahasil and RI Circle).


## Added in v1.2 — Kalahandi District First-Priority Coverage
- Kalahandi is now a district-level pilot in the Odisha directory, alongside the existing Sambalpur pilot. It is not a replacement for Sambalpur; both are required for a nationwide app.
- Added verified district administrative structure: Bhawanipatna and Dharmagarh sub-divisions; 13 blocks; 13 tahasils; 310 Gram Panchayats. Added block and tahasil selectors, with sub-division labels.
- Added official links for Kalahandi Collectorate, block list, block-wise GP list, tahasil list, village/GP information, and the district disaster-management plan.
- Added a Kalahandi block selection guidance panel and common e-District link. No unverified BDO personal names, phone numbers, or office timings have been invented.
- Important data reconciliation: the Kalahandi district site and Mission Shakti district page report 2,253 villages; the district DDMP 2025–26 table reports 2,250. This difference is flagged for source reconciliation before publishing an in-app village count or village-level mapping.
- Pending for full Kalahandi completion: searchable 310-GP data inside app, verified village-to-GP mapping, current BDO/ तहसीलदार/department office contacts, district service workflows and fees/documents, police/health/education/municipal service directories, escalation routes and local-language help.
- Official sources: https://kalahandi.odisha.gov.in/en/about-district/administrative-setup/subdivision-blocks ; https://kalahandi.odisha.gov.in/en/about-district/administrative-setup/village-panchayats ; https://kalahandi.odisha.gov.in/en/about-district/administrative-setup/tahasil-list ; https://rdcsdbmp.nic.in/kalahandi-district-grampanayat/ ; https://kalahandi.odisha.gov.in/sites/default/files/2025-07/DDMP%20Kalahandi%20FY%202025-26.pdf


## Added in v1.3 — Kalahandi Block-wise Gram Panchayat Counts
- Added an in-app block-wise GP count summary for all 13 Kalahandi blocks, based on the numbered entries in the official Southern Revenue Division GP list.
- Selecting a Kalahandi block now displays its GP entry count alongside the existing office-verification warning.
- Added a direct link to the official 310-entry Kalahandi GP list.
- Count summary: Kalampur 11; Karlamunda 12; Kesinga 26; Koksara 22; Golamunda 28; Jaipatna 22; Junagarh 34; Thuamul-Rampur 24; Narla 26; Dharmagarh 24; Bhawanipatna 36; Madanpur-Rampur 19; Lanjigarh 26.
- Limitation: GP names are not yet stored as an offline/searchable in-app dataset, and village-to-GP mapping is still pending. Counts reflect the numbered entries on the official source page and should be rechecked if the government list changes.
- Source: https://rdcsdbmp.nic.in/kalahandi-district-grampanayat/ (official Southern Revenue Division, Government of Odisha; page shows entries 1–310).


## Data-quality correction — Kalahandi GP counts
- Rechecked block-wise totals against the numbered official Southern Revenue Division list (entries 1–310). Kesinga has 26 entries and Jaipatna has 22; the earlier v1.3 summary showed 27 and 21 respectively. The district total remains 310.
- The official page displays “Last Updated: 26.06.2020”. Treat the data as an official historical directory, not a guarantee that GP boundaries/names remain unchanged today. Verify with the Block/GP office before relying on it.
- Source: https://rdcsdbmp.nic.in/kalahandi-district-grampanayat/


## v1.4 — Installable PWA foundation and offline guide shell
- Added `manifest.webmanifest` with standalone display, app metadata, shortcuts and SVG app icon.
- Added `service-worker.js` to cache the home page, core guide pages and manifest after the first successful online visit.
- Registered the service worker from the home page on HTTP(S).
- This is an installable-PWA foundation; actual install prompt/availability depends on browser support and HTTPS hosting.
- Offline use is limited to cached app pages and previously cached assets. Live government portals, current office contacts, submissions, AI and synchronization do not work offline.
- No paid hosting/API or new database was added. Existing Supabase project was not touched.
- Not yet physically tested on Android or verified on GitHub Pages; test installation and offline reload after deployment.


## v1.5 — Universal Service Hub and Problem Intake Wizard
- Added `modules.html` with a searchable 12-area universal service catalog: government schemes/services, police/safety, legal/courts, health/hospitals, education/scholarships, jobs/skills, farmer/rural services, business/banking, civic utilities, technical/engineering, private services, and digital services.
- Added a reusable issue-intake wizard with category, state, optional district, user role, urgency, and a short problem description.
- Generates a general-purpose checklist, safety notice for urgent cases, and a ready-to-say help-desk script; users can copy or print it.
- Added optional local-only case notes in browser storage (up to 20 entries). This is not connected to a government case-tracking system. Do not store sensitive personal information.
- Linked the hub from the home page and added it to the PWA offline shell.
- Limitation: state/district fields currently personalize the saved note only; they do not yet retrieve local laws, live contacts, verified eligibility, or district-specific workflows. The generated checklist is a rules-based starter, not AI or professional advice. Full 22-language translation and verified content packs remain pending.


## v1.6 — Unified App Dashboard
- Added `app.html` as a single mobile-first entry point that connects the existing case guide, rules-based guidance engine, universal service hub, official directory and state/district directory.
- Added a local universal search across 22 curated service/help entries and known official portals; this searches the app's built-in index and does not query government databases or the live web.
- Added the full 28-state/8-UT selector. Odisha opens the existing district pilot; other regions are clearly marked as awaiting verified district-level content.
- Added a guided problem checklist for 11 issue types, urgency notice, a copyable help-desk script, print/PDF, and optional local-only saved plan/shortcuts.
- Added direct dial shortcuts for 112, 1930, 1915 and 1947. Sensitive data is discouraged; no user information is sent to a server by this page.
- Linked the dashboard from the home page, added a PWA shortcut, and included it in the v3 offline shell.
- Important limitations: this is a client-side PWA prototype. Search is limited to the curated local index; there is no AI, backend account, cloud sync, official application submission, live case tracking, or verified district data for all India. Speech and full translation are not included in this dashboard. Browser/Android installation and offline behavior still require device testing.


## v1.7 — Local case record controls
- Added a restore button to reopen the last saved problem plan on the same browser/device.
- Added JSON export so a user can keep a portable backup of the saved case plan.
- Added a separately confirmed delete action that removes only the saved case record; saved service shortcuts remain untouched.
- Added basic shape checks and length limits when reopening a stored record. Records remain local to the device; there is no account, cloud backup, or cross-device sync.
- Bumped the service-worker cache version so installed users can receive the updated dashboard after the browser refreshes its app cache.


## v1.8 — Accessible dashboard language and voice controls
- Added a dashboard interface language selector for Hindi, Odia and English. The selected interface language is remembered locally on the device.
- The language selector translates the dashboard's primary headings, search controls, problem-intake labels/buttons and shortcut/emergency section labels. It does not yet translate every linked page, every service entry, or the rules-generated guidance text; those remain Hindi-first.
- Added optional browser speech recognition to dictate the short problem description, when supported by the browser/device. Recognition language follows the selected dashboard language; Odia recognition availability depends on the browser's speech service.
- Added optional text-to-speech for generated action steps. Generated steps are currently Hindi, so speech playback deliberately uses Hindi voice settings even if the dashboard labels are set to Odia or English.
- All speech features are feature-detected and show a fallback message when unsupported. Audio is processed by the browser/device speech service; check its own privacy terms. Do not dictate secrets or sensitive personal details.
- Updated the offline cache version to v5. This is a prototype accessibility improvement, not full 22-language translation or guaranteed offline speech.


## v1.9 — Searchable Kalahandi Gram Panchayat directory
- Added an offline-capable JSON dataset with all 310 numbered Gram Panchayat entries from the Revenue Divisional Commissioner, Southern Division, Government of Odisha's Kalahandi GP list.
- Added search by GP name/serial number and a 13-block filter in the Kalahandi district panel. Results show source serial number and block mapping.
- Preserved the published spelling and repeated names as listed; the source is historical and states “Last Updated: 26.06.2020”. This is not a guarantee of current GP boundaries/names. Confirm with the current Block/GP office and LGD before relying on the mapping.
- The dataset contains GP-to-block mapping only. It does not contain village-to-GP mapping, LGD codes, current elected representatives, office contacts, fees, or service eligibility.
- Added the JSON file to the offline precache and static audit (310 entries, 13 blocks, unique serials, source metadata).
- Source: https://rdcsdbmp.nic.in/kalahandi-district-grampanchayat/ (Revenue Divisional Commissioner, Southern Division, Government of Odisha; page last updated 26 June 2020).


## v2.0 — Personal Kalahandi Assistant
- Repositioned the main dashboard as a personal Kalahandi-first app instead of a broad all-India service catalogue.
- Removed the all-India state picker from the primary dashboard and replaced it with a direct Kalahandi district entry point.
- Simplified top navigation to the personal dashboard, Kalahandi directory, case notes, and official help.
- Replaced generic dashboard quick links with Kalahandi GP search, block/tahasil directory, Kalahandi Collectorate, Odisha e-District, Bhulekh, Odisha One, rural services, and emergency help.
- Updated PWA app name, description, and shortcuts for Kalahandi.
- Existing guide pages, Sambalpur pilot, national references, case tools, and source data are retained in the feature branch. They are no longer promoted as the main dashboard experience; no project files were permanently deleted.
- The 310-entry Kalahandi GP source remains historical (official page last updated 26 June 2020); current GP details must be confirmed with the relevant Block/GP office.
- This is still a code-level prototype. No live deployment, Android device test, account sync, or Play Store publication has been performed.

- v2.1: Kalahandi directory now opens by default; preferred Kalahandi block and tahasil can be remembered locally on this device (no account/cloud sync). PWA cache version v8.

- v2.2: Case Guide and Official Help now share the compact Kalahandi-first navigation. The national help links are retained as secondary references; the broad Universal Service Hub is no longer promoted on the personal dashboard.

## Kalahandi local office directory — December 2026

The district office guide now includes the officially published list of 13 blocks and 13 tahasils, plus RI Circle and Gram Panchayat counts. It also links the Odisha Police “Know Your Station” directory and shows published station contact numbers with a reminder to verify before calling. Source pages are linked inside `district-offices.html`. Emergency calls should use 112; this guide is informational and is not a live dispatch service.

The offline shell cache was incremented to v76 so existing installs can refresh the expanded district directory through the content update package.

The district office guide also includes the district administration contacts currently published on the official Kalahandi “Who’s Who” page. Confirm the current officer and phone number on that page before relying on it.


## Current build and release status — 15 December 2026
- The active development branch is `jan-sahayak-universal-guide`; the default branch and unrelated Smart Digital Seva files remain isolated.
- The Android APK build and static validation workflows passed for commit `9302316aea7551ea73eb8374c41e1a41ce47ec9c`.
- The automatic content-update workflow now creates a detached RSA signature and is configured to publish `manifest.sig` with the manifest and ZIP package.
- Signed content publishing is intentionally blocked until the repository owner adds the Actions secret `JAN_SAHAYAK_UPDATE_PRIVATE_KEY`. The workflow fails closed when the secret is absent; unsigned updates must never be published.
- No private-key or keystore file is tracked in the repository. Keep the private signing key in secure offline backup and GitHub Actions Secrets only.
- The current CI APK is a debug build artifact, not a production-signed Play Store release. Physical installation, offline behavior, update/rollback, accessibility, and real-device testing remain pending.
- Do not describe the app as complete or launch-ready until the Odia-only screen audit, official local-data verification, signed update test, production signing, and physical device test are completed.
