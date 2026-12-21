# 앱인토스 기술 검증 M0

[베타 X1](https://github.com/haram8009/naneozim/issues/359) · [웹 SDK](https://developers-apps-in-toss.toss.im/ai-vibe-coding/tutorials/webview.md) · [비게임 출시 가이드](https://developers-apps-in-toss.toss.im/checklist/app-nongame.md) · [토스 로그인](https://developers-apps-in-toss.toss.im/guide/authentication/intro.md)

착수 시 공식 문서를 다시 확인한다. 실험은 별도 브랜치·테스트 계정·합성 방만 사용한다. A 1인일, B 2인일의 타당성 검증이며 정식 로그인·출시 구현은 별도 산정한다.

- [ ] A는 기존 Vue 프로젝트를 빌드하고 SDK 연결 후 테스트 스킴으로 실제 기기에서 시작·뒤로가기·초대 경로 보존을 비교한다. 공통 업무 로직과 login, shareInvite, installGuide의 플랫폼 경계를 적는다. 토스에서 카카오 로그인이나 웹 설치 유도를 표시하지 않는다.
- [ ] B는 별도 테스트 출처에서 API 통신, iOS 쿠키 제한과 재진입 인증을 검증한다. 운영 쿠키를 완화하지 않는다. 토스 로그인과 연결 해제 정책, 탈퇴·재가입 처리를 기록한다.
- [ ] 웹 계정 A와 토스 계정 B가 같은 합성 방에 참여해 공개 짐만 함께 보는지 확인한다. 공유 정책상 직접 교차 초대가 불가능하면 정책 검토 과제로 남긴다. 이름이나 초대 토큰만으로 계정을 병합하지 않는다.
- [ ] 실험 결과표는 기기, SDK 버전, 실행 환경, 재현 순서, 성공·실패·미검증, 계약 변경 필요 여부로 작성한다. 콘솔 권한이 없으면 빌드 증거와 미검증 항목을 구분한다. 인증·공유·화면 규격 차이가 크면 같은 저장소에서 진입점 분리를 비교한다.

첫 베타는 웹이다. 실험 결과가 베타 점수에 섞이지 않도록 하고 [실제 그룹 기준](beta-analytics.md) 충족 후 정식 개발을 검토한다.
