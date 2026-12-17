# Danh s?ch ca ki?m th? Patient

K?t qu? ch?t; kh?ng bao g?m c?c l??t th?m d? ban ??u. C?c ca c? th? ch?a nhi?u assertion.

## api-results.json

| # | Ca ki?m th? | K?t qu? |
|---:|---|---|
| 1 | AUTH unauth /patient/medical-profile | PASS |
| 2 | AUTH unauth /patient/food-diary | PASS |
| 3 | AUTH unauth /patient/bristol-logs | PASS |
| 4 | AUTH unauth /patient/medications | PASS |
| 5 | AUTH unauth /patient/notifications | PASS |
| 6 | AUTH unauth /chat/sessions | PASS |
| 7 | AUTH validation empty | PASS |
| 8 | AUTH validation bad email | PASS |
| 9 | AUTH validation weak password | PASS |
| 10 | AUTH validation blank name | PASS |
| 11 | AUTH validation UTF8 password | PASS |
| 12 | AUTH register a | PASS |
| 13 | AUTH unverified login a | PASS |
| 14 | AUTH verify a | PASS |
| 15 | AUTH token single use a | PASS |
| 16 | AUTH login a | PASS |
| 17 | AUTH register b | PASS |
| 18 | AUTH unverified login b | PASS |
| 19 | AUTH verify b | PASS |
| 20 | AUTH token single use b | PASS |
| 21 | AUTH login b | PASS |
| 22 | AUTH duplicate email | PASS |
| 23 | AUTH wrong password | PASS |
| 24 | AUTH tampered JWT | PASS |
| 25 | AUTH Patient cannot access /cms/users | PASS |
| 26 | AUTH Patient cannot access /cms/dashboard/summary | PASS |
| 27 | AUTH Patient cannot access /documents | PASS |
| 28 | PROFILE empty | PASS |
| 29 | PROFILE save | PASS |
| 30 | PROFILE isolated B | PASS |
| 31 | PROFILE boundary heightCm 29 | PASS |
| 32 | PROFILE boundary heightCm 301 | PASS |
| 33 | PROFILE boundary weightKg 0 | PASS |
| 34 | PROFILE boundary weightKg 501 | PASS |
| 35 | PROFILE boundary dateOfBirth 2099-01-01 | PASS |
| 36 | PROFILE boundary gender INVALID | PASS |
| 37 | PROFILE boundary emergencyContactPhone abc | PASS |
| 38 | PROFILE boundary medicalHistory aaaaaaaaaaaa | PASS |
| 39 | PROFILE incomplete emergency contact | PASS |
| 40 | PROFILE update version | PASS |
| 41 | PROFILE stale version | PASS |
| 42 | food-diary create | PASS |
| 43 | food-diary read own | PASS |
| 44 | food-diary isolated list | PASS |
| 45 | food-diary foreign update | PASS |
| 46 | food-diary foreign delete | PASS |
| 47 | food-diary update | PASS |
| 48 | food-diary pagination ?page=-1 | PASS |
| 49 | food-diary pagination ?size=0 | PASS |
| 50 | food-diary pagination ?size=101 | PASS |
| 51 | food-diary pagination /trend?days=0 | PASS |
| 52 | food-diary pagination /trend?days=366 | PASS |
| 53 | food-diary pagination ?date=bad | PASS |
| 54 | food-diary VN date | PASS |
| 55 | food-diary delete | PASS |
| 56 | food-diary deleted hidden | PASS |
| 57 | food-diary trash visible | PASS |
| 58 | food-diary foreign restore | PASS |
| 59 | food-diary restore | PASS |
| 60 | food-diary restored visible | PASS |
| 61 | food-diary reject future | PASS |
| 62 | food-diary oversize notes | PASS |
| 63 | bristol-logs create | PASS |
| 64 | bristol-logs read own | PASS |
| 65 | bristol-logs isolated list | PASS |
| 66 | bristol-logs foreign update | PASS |
| 67 | bristol-logs foreign delete | PASS |
| 68 | bristol-logs update | PASS |
| 69 | bristol-logs pagination ?page=-1 | PASS |
| 70 | bristol-logs pagination ?size=0 | PASS |
| 71 | bristol-logs pagination ?size=101 | PASS |
| 72 | bristol-logs pagination /trend?days=0 | PASS |
| 73 | bristol-logs pagination /trend?days=366 | PASS |
| 74 | bristol-logs pagination ?date=bad | PASS |
| 75 | bristol-logs VN date | PASS |
| 76 | bristol-logs delete | PASS |
| 77 | bristol-logs deleted hidden | PASS |
| 78 | bristol-logs trash visible | PASS |
| 79 | bristol-logs foreign restore | PASS |
| 80 | bristol-logs restore | PASS |
| 81 | bristol-logs restored visible | PASS |
| 82 | bristol-logs reject future | PASS |
| 83 | bristol-logs oversize notes | PASS |
| 84 | FOOD validate description | PASS |
| 85 | FOOD validate description | PASS |
| 86 | FOOD validate mealType | PASS |
| 87 | FOOD validate symptomOnsetMinutes | PASS |
| 88 | BRISTOL boundary 0 | PASS |
| 89 | BRISTOL boundary 8 | PASS |
| 90 | BRISTOL boundary null | PASS |
| 91 | BRISTOL valid edge 1 | PASS |
| 92 | BRISTOL valid edge 7 | PASS |
| 93 | FOOD SQL LIKE literal | PASS |
| 94 | ANALYTICS /patient/adherence | PASS |
| 95 | ANALYTICS /patient/food-diary/trend?days=30 | PASS |
| 96 | ANALYTICS /patient/bristol-logs/trend?days=30 | PASS |
| 97 | ANALYTICS /patient/food-diary/sensitivity-profile?days=90 | PASS |
| 98 | MED create | PASS |
| 99 | MED foreign update | PASS |
| 100 | MED foreign confirm | PASS |
| 101 | MED empty times | PASS |
| 102 | MED duplicate times | PASS |
| 103 | MED end before start | PASS |
| 104 | MED blank medicine | PASS |
| 105 | MED invalid time | PASS |
| 106 | MED too many times | PASS |
| 107 | MED due notification | PASS |
| 108 | MED confirm | PASS |
| 109 | MED duplicate confirm | PASS |
| 110 | MED wrong scheduled time | PASS |
| 111 | MED update | PASS |
| 112 | MED stale update | PASS |
| 113 | MED stale delete | PASS |
| 114 | MED confirmations list | PASS |
| 115 | NOTIFICATION read settings | PASS |
| 116 | NOTIFICATION update settings | PASS |
| 117 | NOTIFICATION invalid settings | PASS |
| 118 | NOTIFICATION list | PASS |
| 119 | NOTIFICATION foreign read | PASS |
| 120 | NOTIFICATION read | PASS |
| 121 | NOTIFICATION unread | PASS |
| 122 | NOTIFICATION read all | PASS |
| 123 | NOTIFICATION unread count | PASS |
| 124 | TRIAGE mild | PASS |
| 125 | TRIAGE warning | PASS |
| 126 | TRIAGE invalid enum | PASS |
| 127 | TRIAGE missing fields | PASS |
| 128 | TRIAGE history | PASS |
| 129 | KNOWLEDGE /faqs | PASS |
| 130 | KNOWLEDGE /faqs/categories | PASS |
| 131 | KNOWLEDGE /articles | PASS |
| 132 | KNOWLEDGE /articles/categories | PASS |
| 133 | KNOWLEDGE /catalogs/SYMPTOM | PASS |
| 134 | KNOWLEDGE missing article | PASS |
| 135 | KNOWLEDGE bad page | PASS |
| 136 | KNOWLEDGE oversized search | FAIL |
| 137 | PDF valid | PASS |
| 138 | PDF inverted range | PASS |
| 139 | CHAT create session | PASS |
| 140 | CHAT bootstrap idempotent | PASS |
| 141 | CHAT foreign session history | PASS |
| 142 | CHAT foreign delete | PASS |
| 143 | CHAT foreign stream | PASS |
| 144 | CHAT blank | PASS |
| 145 | CHAT oversize | PASS |
| 146 | CHAT stream complete | PASS |
| 147 | CHAT history persisted | PASS |
| 148 | CHAT replay same request | PASS |
| 149 | CHAT no duplicates after replay | PASS |
| 150 | CHAT foreign rating | PASS |
| 151 | CHAT rating | PASS |
| 152 | CHAT PDF | PASS |
| 153 | CHAT cancel old | PASS |
| 154 | CHAT next question | PASS |
| 155 | CHAT cancelled saved | PASS |
| 156 | CHAT AI failure SSE | PASS |
| 157 | AUTH logout | PASS |
| 158 | AUTH revoked token | PASS |
| 159 | AUTH change password | PASS |
| 160 | AUTH old JWT after password change | PASS |
| 161 | AUTH login new password | PASS |
| 162 | AUTH password history | PASS |
| 163 | AUTH forgot existing | PASS |
| 164 | AUTH forgot nonexistent | PASS |
| 165 | AUTH reset | PASS |
| 166 | AUTH reset single use | PASS |
| 167 | AUTH login reset password | PASS |

## api-edge-results.json

| # | Ca ki?m th? | K?t qu? |
|---:|---|---|
| 1 | BOUNDARY /faqs?q=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa | FAIL |
| 2 | BOUNDARY /articles?q=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa | FAIL |
| 3 | BOUNDARY /articles?size=101 | PASS |
| 4 | BOUNDARY /patient/notifications?page=-1 | PASS |
| 5 | BOUNDARY /patient/notifications?size=0 | PASS |
| 6 | BOUNDARY /patient/adherence?days=0 | PASS |
| 7 | TRIAGE history capped at 100 and belongs to caller | PASS |
| 8 | PROFILE decimal value must not silently change | FAIL |
| 9 | BRISTOL fractional type must be rejected | FAIL |
| 10 | PROFILE concurrent update one success one conflict | PASS |
| 11 | MED concurrent confirmation exactly one record | PASS |
| 12 | MED future course cannot confirm | PASS |
| 13 | MED inactive cannot confirm | PASS |
| 14 | UPLOAD valid PNG | PASS |
| 15 | UPLOAD MIME spoof rejected | PASS |
| 16 | UPLOAD more than 5 files rejected | PASS |
| 17 | UPLOAD larger than 10MB rejected | PASS |
| 18 | UPLOAD accepted files rolled back if a later file is invalid | FAIL |
| 19 | UPLOAD owner download | PASS |
| 20 | UPLOAD foreign download blocked | PASS |
| 21 | UPLOAD foreign session blocked | PASS |
| 22 | UPLOAD valid PDF extraction and answer | PASS |
| 23 | CHAT cancel another patient cannot cancel owner | PASS |
| 24 | CHAT out of order lower sequence is cancelled | PASS |
| 25 | CHAT delete session removes saved attachments from disk | FAIL |
| 26 | CORS untrusted origin denied | PASS |
| 27 | CORS configured frontend allowed | PASS |

## ui-results.json

| # | Ca ki?m th? | K?t qu? |
|---:|---|---|
| 1 | desktop / | PASS |
| 2 | desktop /medical-profile | PASS |
| 3 | desktop /food-diary | PASS |
| 4 | desktop /food-diary-history | PASS |
| 5 | desktop /food-sensitivity | PASS |
| 6 | desktop /bristol | PASS |
| 7 | desktop /bristol-history | PASS |
| 8 | desktop /medications | PASS |
| 9 | desktop /notifications | PASS |
| 10 | desktop /chat | PASS |
| 11 | desktop /symptom-assessment | PASS |
| 12 | desktop /articles | PASS |
| 13 | desktop /faq | PASS |
| 14 | desktop /change-password | PASS |
| 15 | desktop /adherence | PASS |
| 16 | desktop /chat-history | PASS |
| 17 | mobile / | PASS |
| 18 | mobile /medical-profile | PASS |
| 19 | mobile /food-diary | PASS |
| 20 | mobile /food-diary-history | PASS |
| 21 | mobile /food-sensitivity | PASS |
| 22 | mobile /bristol | PASS |
| 23 | mobile /bristol-history | PASS |
| 24 | mobile /medications | PASS |
| 25 | mobile /notifications | PASS |
| 26 | mobile /chat | PASS |
| 27 | mobile /symptom-assessment | PASS |
| 28 | mobile /articles | PASS |
| 29 | mobile /faq | PASS |
| 30 | mobile /change-password | PASS |
| 31 | mobile /adherence | PASS |
| 32 | mobile /chat-history | PASS |
| 33 | AUTH protected UI without login | PASS |
| 34 | AUTH public page /login | PASS |
| 35 | AUTH public page /register | PASS |
| 36 | AUTH public page /forgot-password | PASS |
| 37 | AUTH public page /reset-password | PASS |
| 38 | AUTH public page /verify-email | PASS |

## ui-functional-results.json

| # | Ca ki?m th? | K?t qu? |
|---:|---|---|
| 1 | UI login form validation and real login | PASS |
| 2 | UI profile decimal round trip | FAIL |
| 3 | UI food required field create edit delete restore XSS | PASS |
| 4 | UI Bristol validation and create | PASS |
| 5 | UI medication validation create confirm pause | PASS |
| 6 | UI triage five step mild assessment persisted | PASS |
| 7 | UI triage immediate warning shortcut | PASS |
| 8 | UI chat second question stops first and survives reload | PASS |
| 9 | UI GIF attachment accepted by picker should send | FAIL |
| 10 | UI revoked session prompts login | PASS |
| 11 | UI no uncaught JavaScript errors | FAIL |

## realtime-results.json

| # | Ca ki?m th? | K?t qu? |
|---:|---|---|
| 1 | WS authenticated own channel connection | PASS |
| 2 | WS rejects missing token | PASS |
| 3 | WS rejects tampered token | PASS |
| 4 | WS rejects foreign subscription | PASS |
| 5 | WS rejects admin subscription | PASS |
| 6 | WS prevents client publishing messages | PASS |
| 7 | WS receives real medication notification | PASS |
| 8 | WS logout invalidates existing connection | FAIL |
| 9 | WS revoked token cannot reconnect | PASS |
| 10 | TRIAGE foreign check-in denied | PASS |
| 11 | TRIAGE check-in invalid response | PASS |
| 12 | TRIAGE patient safe closes alert and repeated check-in idempotent | PASS |
| 13 | AUTH repeated incorrect password locks account | PASS |

## pdf-results.json

| # | Ca ki?m th? | K?t qu? |
|---:|---|---|
| 1 | PDF health two pages Vietnamese text data and no clipping | PASS |
| 2 | PDF chat content sources and Vietnamese text | PASS |
| 3 | PDF health section heading stays with first content row | FAIL |
