# Cadence

Personal Android expense-tracking app built in Google AI Studio

## Features
- **Quick numpad logging:** Fast entry with an inverted numpad, income/expense math, and account transfers
- **Needs & Wants buckets:** Multi-account tracking where `Needs` logs expenses directly and `Wants` pairs a customizable savings slider with dynamic daily **Safe To Spend** pacing
- **Subcategories:** Editable subcategories that roll up into parent `Needs` / `Wants` totals
- **Speed & history:** Favorite entries, one-tap Copy Entry, and searchable/editable history logs

<img width="333" height="726" alt="2026-12-21_08-48" src="https://github.com/user-attachments/assets/67fbc1d4-01ff-44c0-8fd7-1d5d98605840" />
<img width="334" height="728" alt="2026-12-21_08-48_1" src="https://github.com/user-attachments/assets/6fb9f4ea-a50f-4ab2-bc4e-a753e53c7ace" />

<img width="315" height="724" alt="2026-12-21_08-50" src="https://github.com/user-attachments/assets/b48c38cf-ee98-4dd3-8f53-75b9d844e363" />
<img width="322" height="730" alt="2026-12-21_08-49" src="https://github.com/user-attachments/assets/e8621aeb-13ee-44bc-8572-3eb98f3705ae" />

<img width="334" height="725" alt="2026-12-21_08-51" src="https://github.com/user-attachments/assets/0541720c-95ca-4e2e-8d2e-2dc0f79a8a67" />
<img width="323" height="724" alt="2026-12-21_08-51_1" src="https://github.com/user-attachments/assets/cb740d7b-acce-4779-b853-e222062c4b3b" />


#### <ins>App Cycle Plan</ins>

**Phase 1**
- [x] Core app, "The DMZ" ledger, and Tallies tracker built & running
- [x] Realign versioning from v6.0 back to v1.6 to establish ghetto version control system 
- [X] UI Polish + audit of superfluous code
- [ ] ~~7 day real world test~~
- [ ] ~~take scratchpad UI/UX/Bug notes from real world use test and whiteboard turns with Gemini to fix real-use-issues~~
- [ ] ~~Use Case Audit "do I need this to do more?"~~
- [x] last adjustments before 2.0 release

**Phase 2 (v2.0) (Current) ** 
- [x] App version now v2.0
- [x] Phase Goal: Integration with Island (specifically Brief) of Essentials through island sdk (sameerasw/essentials)
- [x] Parity with Minus
- [ ] Evolve past parity
- [ ] last adjustments before v3.0 release

**Phase 3**
- Cadence development is unhooked from AI Studio/Play Store and run thru Android Studio to remove permission guardrails.
- My repo added to Orion Store "Orbit" (personal tracker) so I continue to auto-fetch updates in an automatic flow process like Play Store did when on guardrails. APKs now must be attached to releases to allow Orbit (in Orion) to fetch.
- NotificationListener permission added to Cadence
- Feature implementation to listen to notis, grab data and turn it into actionable Cadence automation thru the listener and regex
- last adjustments before v4.0 release

**Phase 4**
- Implementation of WearOS companion

**Phase 5**
- Cadence is moved to a maintenance life-cycle (v5.0) to prevent scope-creep or bloat.
- New app development cycle to continue examining AI Assisted Bespoke Application feasibility of real-world-use tools (in other words an app that solves a problem I actually have not an app that invents a problem to justify need for app to solve the invented problem!) 
