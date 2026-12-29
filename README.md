# My Days (나의하루) v0.2.4
- 패키지: kr.ds.diarylife / versionCode 15 / minSdk 26 / targetSdk 35
- 기존 v0.1.3 데이터 구조(entries.json, media), NAS 설정 및 원본 서명 유지.
- Journey ZIP 가져오기: 설정에서 별도로 실행, 기존 자료에 추가, 원본 ID 기반 중복 건너뜀, 첨부 오류 시 배치 취소. HTML은 평문으로 표시하고 원본 JSON을 내부 보존. 영상 코덱 지원은 기기에 따라 다름. ZIP 압축 해제 최대 128GiB, Journey JSON당 16MiB, 500,000개 파일. 충분한 기기 저장 공간이 필요하며 나누어 가져오기를 권장.
- 장소 화면 Google Maps SDK for Android: 사진 썸네일 및 위치 사진 클러스터, 전체/현재 위치, 확대/축소, 일기 목록 연결. Google Play 서비스 및 인터넷 필요. 일기와 사진 원본은 Google 지도에 업로드하지 않음. 지도 화면 위치/지도 요청은 지도 서비스에 전달됨.
- 달력의 연월 이동 버튼 제거, 오늘 버튼 유지.
- 기존 NAS HTTPS WebDAV 수동 백업/복원 유지. v0.1.5에서 기존 자체 복원 8GiB 제한 개선. 대용량 NAS 동기화는 별도 작업.
## 빌드
Gradle 8.9, JDK 17, Android SDK 35. GitHub Actions의 MAPS_API_KEY secret을 환경 변수로 전달하여 manifest placeholder에 주입. 원본 서명 키와 암호는 로컬 보안 저장소 또는 DIARY_KEYSTORE_BASE64, DIARY_KEY_PASSWORD secrets로만 관리. API 키, 개인 일기, NAS 설정 및 서명 키는 소스에 포함하지 않음.
공개 저장소에서 APK 내 키가 노출되지 않도록 CI 결과물은 공개 수신 인증서로 암호화하여 전달. 수신 개인키는 저장소에 포함하지 않음. 서명 secrets 미설정 시 수신자가 원본 키로 로컬 서명. 향후 비공개 저장소로 변경하면 개인 CI 연결 방식을 재검토.
원본 서명 인증서 SHA-256: 8732e47019ffffd970ab40e01c8db907f3cab653675e721ad75b05a84c4b11a1
SHA-1: 53ea47c6c5f96ce97ac90df65ecf0517811fa4c8
## 테스트
node test-logic.cjs. 실제 기기 Google 지도 인증, GPS, 영상 재생, NAS 및 대용량 가져오기는 실제 기기에서 확인 필요.

## v0.1.5 / versionCode 6
- 날짜별 일기 카드, 시간 강조, 본문 2줄, 우측 정사각형 사진/복수 사진 표시, 제목 없으면 숨김. 일기 탭만 + 아이콘.
- 장소 지도: 상단 헤더, 전체/현재/확대/축소/작성 버튼 제거. 진입 시 저장 좌표 전체 맞춤(일기 상세에서 이동하면 해당 위치). EXIF 회전에 따라 원본 사진을 지도 썸네일로 정상 표시. 원본 변경 없음.
- 통합 백업 가져오기: ZIP 중앙 디렉터리 기반 형식 감지(My Days 또는 Journey), ZIP64, CRC와 크기 확인. 8GiB 복원 한도 제거(최대 압축 해제 128GiB, 파일 500,000개). My Days 복원은 기존 자료 교체 확인 후 임시 디렉터리 검증 및 교체. Journey는 각 일기 확인 및 개별 커밋, 중단/실패 후 같은 ZIP을 재선택하면 저장된 ID 건너뜀. 접근 가능한 로컬 ZIP은 직접 읽고, 비탐색형 공급자는 임시 압축 파일에 복사(그만큼 추가 저장 공간 필요). 실제 30GB 기기 테스트는 미실시. 손상/불완전 ZIP은 재다운로드 필요. 진행률 및 중단 지원.
- 호스트 테스트: 실제 샘플 ZIP CRC, 작은 ZIP64 구조, 잘린 ZIP, 경로 오류, 취소 및 기존 UI 로직. Android 실제 가져오기/사진 표시/NAS 및 장시간 30GB 동작은 휴대전화에서 확인할 것.

## v0.1.6
- Detail representative photo and horizontal diary navigation; original-photo viewer with swipe.
- Cached, orientation-corrected thumbnails.
- HTTPS WebDAV connection verification, Android Keystore encrypted credentials, manual and scheduled incremental backup to configured folder. Original files retained; NAS deletions are not propagated.

## v0.1.7
- Header only on diary tab; rounded NAS dialog with aligned controls.
- Drag-following diary swipe and neighboring preview.
- Opt-out automatic current weather (Open-Meteo), stored with diary JSON; past entries do not receive present weather.
- Exact comma-formatted map marker counts and regional cluster titles with cached reverse geocoding.

## v0.1.8
- Automatic hourly location/date weather from Open-Meteo forecast and archive; existing Journey weather preserved, older diaries populated sequentially while app is open, rate-limited and cached. Open-Meteo data CC BY 4.0 (https://open-meteo.com/).
- Weather-only merge never prunes media.
- Gallery filters, unified backup settings, consistent typography and light blue FAB.

## v0.1.9 / versionCode 10
- Editor: weather and shortened display-only address together; full address kept in the entry, smaller attachment button and 16px spacing, no textarea resize handle, light-blue save button.
- App-style discard dialog only when date, time, title, text or attached media changes; automatic location/weather do not trigger it. Cancel retains the draft.
- Remove the location-lookup footer wording; keep weather source attribution above the version. No changes to stored diary/media/NAS data format.

## v0.2.0 / versionCode 11
- Keyboard-first editor: native IME request, date header (tap to change), automatic time and weather/location, no title input, existing title remains stored, photo and location toolbar; new entry first-photo EXIF metadata retained unless date was chosen; editing preserves existing dates. Location dialog updates from current GPS.
- Multiple optional activities stored as additive activity ID array, activity-only entries allowed; visible in list/detail.
- Delete only from editor with in-app confirmation. Activity story first even in empty timeline; local month/year counts deduplicated by diary date, drill-down to matching diaries.
- No NAS or diary file format migration; existing fields, media and signing certificate remain unchanged.

## v0.2.1 / versionCode 12
- Show only activities actually recorded in the selected month/year and the story count preview; empty-period message instead of zero rows.
- Place activity icons directly after weather on the time row of diary cards and details, wrapping only as needed.
- Boxing/running/gym/ski are independent selectable activities in the existing activity panel; the generic exercise option is retired for new selection, but its historical ID remains visible as 운동(기존) without reassigning it. Unknown pre-existing activity values are retained on edit. Approved vector sport icons and diagonal outline airplane applied.
- Back from a changed existing diary autosaves; unchanged diary exits without writing; new diary keeps discard confirmation. Failed save retains the draft.

## v0.2.2 / versionCode 13
- Favorite activity shortcuts: up to sixteen, reorder/remove/add in the activity panel edit dialog, saved in local preferences; no new tabs.
- Remove the obsolete exercise tag from stored entries on load using atomic JSON replacement; preserve all other fields, future tags and media. Restore/import also cleans it on reload.
- Compact 20dp icons on 36dp buttons, 16dp icon spacing, fixed photo/location and more buttons.
- Android gallery-style Photo Picker (API 33+) for images/videos, multiple selection, no document picker. Older Samsung Gallery fallback. Device/provider availability and EXIF behavior require device test.
- Native Google Maps location picker: center at current GPS, fixed center pin, pan to select, debounced reverse geocoding, recenter, cancel safely, confirm coordinates and refresh weather in the editor. Existing location or country overview when GPS unavailable; address may be unavailable offline.

## v0.2.3 / versionCode 14
- 현재 일기 위치의 날씨 우선 조회; 이전 기록 조회와 독립 실행.
- 자전거, 수영 활동 및 my days 헤더.
- Journey 형태의 ZIP (일기별 JSON 및 원본 첨부) + My Days 전용 복원 메타데이터. 기존 entries.json ZIP도 복원 가능.
- NAS Journey/ ZIP 선택 가져오기, Backup/ ZIP 스냅샷 및 복원. 원본 폴더와 기존 백업을 수정하지 않음.
- 수동 백업은 알림이 있는 dataSync 포그라운드 서비스, SHA-256 검증 후 새 이름으로 확정. 실패 시 최대 두 번 추가 시도. 시스템 시간 제한/강제 종료 시 중단 가능.
- 자동 백업은 기존 설정 유지, 변경된 데이터만 새 스냅샷 저장 (최소 1시간 지연, 일일 정기 확인).
- ZIP 생성 및 복원에 임시 저장 공간 필요; 실제 NAS 및 Journey 앱 상호 가져오기는 기기에서 검증 필요.

## v0.2.4 / versionCode 15
- 설정에서 NAS 상태, 전송량 및 재시도를 확인합니다. 연결 설정, 기기 ZIP 저장과 가져오기, 최근 10회 백업 이력은 백업 설정에 있습니다.
- 64 MiB 초과 NAS 백업은 검증된 .part 파일들과 .mdparts 목록으로 구성됩니다. 같은 Backup 폴더에 모두 보관하고 v0.2.4 이상에서 NAS 백업 복원으로 엽니다. 기존 ZIP도 읽을 수 있습니다. 기기 파일 저장은 단일 ZIP입니다.
- 중단 시 동일 데이터와 앱 캐시 ZIP이 유지되면 완료된 조각을 검증 후 건너뜁니다. 캐시 삭제나 일기 변경 시 새 백업이 필요합니다. 중단된 백업 조각은 서버에 남을 수 있습니다.
- Journey ID가 같고 date_modified가 더 최신인 경우, 기기 편집이 없는 기록만 첨부 확인 후 개별 교체합니다. 이전 버전에서 가져온 첨부 기록은 비교 정보가 부족해 보존합니다.
- 활동 카드 및 도구 모음 아이콘 확대. 자주 쓰는 활동 16개까지 저장 및 복원. 도구 모음 가운데를 좌우로 스크롤하면 추가 활동이 보입니다.
- 설정에서 기기에 ZIP 백업 저장을 바로 실행합니다. Journey 가져오기와 백업 복원은 기기 ZIP 또는 NAS를 선택하며 형식이 다르면 적용 전에 중단합니다.
- Android 10 이상 기기 ZIP은 내 파일 → 다운로드 → My Days에 저장합니다. Android 8~9는 기기 저장 위치를 선택합니다. 로컬 가져오기는 삼성 내 파일을 우선 실행하고 외부 클라우드 제공자 URI를 거부합니다.
- 새 일기는 첫 GPS 사진의 촬영 장소를 우선합니다. GPS 사진이 없으면 자동 위치를 유지하며 직접 선택한 장소와 기존 일기는 덮어쓰지 않습니다. 삼성 갤러리를 우선 사용하고 AndroidX ExifInterface로 위치를 읽습니다.
- 촬영 시각과 장소는 같은 사진을 기준으로 적용합니다. GPS가 없는 사진만 있으면 촬영 시각을 읽을 수 있는 첫 사진을 사용합니다. 수동 지정 날짜는 유지하고 기준 사진 삭제 시 남은 사진에 맞춰 다시 계산합니다.

## v0.2.4 R12 / versionCode 17
- 저장·삭제 완료 토스트 없이 즉시 처리 상태를 표시하며 네이티브 백그라운드 저장으로 UI 응답과 중복 터치 방지를 유지합니다.
- 기존 일기 수정 시 새로 첨부한 사진만 기준으로 날짜, 시간, 위치를 갱신합니다. 직접 지정한 날짜와 위치 우선, 기존 사진/내용 보존, 새 사진 제거 시 기존 메타데이터 복원.
- Journey HTML 문단은 compact 변환으로 자동 추가된 빈 줄을 줄입니다. 기존 기록은 저장된 원본 HTML의 이전 변환 결과와 정확히 같은 텍스트만 변경하고, 직접 수정한 텍스트와 일반 텍스트는 그대로 유지합니다. 한 번만 아래 변환을 검사하도록 표시합니다.
- NAS 설정 및 저장/가져오기 방식, 서명 인증서, 패키지명은 R11과 동일합니다.
