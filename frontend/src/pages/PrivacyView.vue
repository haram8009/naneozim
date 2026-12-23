<script setup lang="ts">
import { useRouter } from 'vue-router'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'
import OldPrivacyLink from '@/pages/privacy-versions/OldPrivacyLink.vue'
import { oldPrivacyVersions } from '@/pages/privacy-versions'

/**
 * 개인정보 처리방침. 로그인 없이 열린다(NT53). 문안의 원본은 docs/plan/privacy-beta.md이고 두 곳을 함께 고친다.
 * 처리하는 정보, 맡기는 업체, 보관 기간이 바뀌면 시행일도 바꾸고, 10번에 전후를 적고, 바꾸기 전 문안을 privacy-versions에 남긴다(#502).
 */
const router = useRouter()

/** 시행일. 화면의 날짜는 여기만 고치면 된다. 문서와 테스트의 날짜도 함께 고친다. 이용 분석을 켜기 7일 전에는 공개한다(#745). */
const effectiveDate = '2026년 12월 31일'

/** 10번에서 전후로 견줄 내용. 최근 것이 먼저다. */
const changes: {
  title: string
  items: { what: string; before: string; after: string }[]
}[] = [
  {
    title: `${effectiveDate}부터 적용하는 내용`,
    items: [
      {
        what: '이용 분석(선택)',
        before: '보내지 않음',
        after: '동의한 탭에서만 쓰거나 본 기능의 기록을 가명 번호로 전송. 받은 날부터 6개월 보관',
      },
      {
        what: '해외에서 처리하는 업체',
        before: 'Oracle Cloud, OpenAI',
        after: '이용 분석에 동의한 경우에만 PostHog(미국)를 더함',
      },
      {
        what: '이용 분석 기록 삭제',
        before: '없음',
        after: '계정과 연결하지 않아 한 사람의 기록만 골라 지우기 어렵다는 점을 적음',
      },
      {
        what: '브라우저 저장소',
        before: '이용 분석에 쓰는 값 없음',
        after: '동의하면 가명 번호와 로그아웃을 알리는 무작위 표시를 저장',
      },
    ],
  },
  {
    title: '2026년 12월 24일에 다시 바뀐 내용',
    items: [
      {
        what: 'AI 전송 경로',
        before: 'SSAFY GMS를 거쳐 OpenAI로 전송',
        after: 'OpenAI로 바로 전송. 보내는 정보는 그대로',
      },
      {
        what: 'OpenAI 안내',
        before: '실제 보관 기간과 처리 국가를 확인 중이라고 적음',
        after: '맡기는 일, 국가, 보관 기간, 연락처, 근거, 거부 방법을 적음',
      },
    ],
  },
  {
    title: '2026년 12월 24일에 바뀐 내용',
    items: [
      {
        what: '카카오계정 이메일',
        before: '받지 않음',
        after: '동의한 경우 내 계정에 표시하고 로그인 세션이 끝날 때까지 보관',
      },
      {
        what: 'AI 전송',
        before: 'AI로 보내는 정보 없음',
        after:
          'SSAFY GMS를 거쳐 OpenAI로 여행지 추천 정보, 허용한 짐 이름과 전송을 확인한 사진을 전송',
      },
      {
        what: '자주 챙기는 짐',
        before: '이름, 수량, 무게, 위치를 저장',
        after: '배터리 용량, 용기 용량, 날 길이 같은 추가 정보도 저장',
      },
      {
        what: '접속 기록 보관',
        before: '30일',
        after: '30일. 접속 시각과 IP 주소만 따로 나눠 3개월',
      },
      { what: '백업 보관', before: '만든 날부터 7일', after: '만든 날부터 최대 5일' },
      {
        what: '카카오와 주고받는 정보',
        before: '받는 정보와 연결을 끊어 달라고 요청하는 것만 적음',
        after: '연결을 끊을 때 보내는 정보도 적음',
      },
      {
        what: '회원 탈퇴 뒤에 남는 기록',
        before: '다른 멤버의 계산이 달라지지 않게 남긴다고만 적음',
        after: '법적 근거와 기간, 누구인지 짐작할 수 있다는 점도 적음',
      },
      { what: '도움받을 기관', before: '없음', after: '분쟁조정위원회와 침해 신고센터 안내' },
      {
        what: '바뀐 내용 안내',
        before: '시행일만 적음',
        after: '전후 비교와 이전 버전을 함께 공개',
      },
    ],
  },
  {
    title: '2026년 12월 23일에 바뀐 내용',
    items: [
      {
        what: '의견 보내기',
        before: '저장하지 않음(12월 29일부터 저장한다고 예고)',
        after: '앞당겨 시행. 보낸 의견과 화면 이름, 앱 버전, 시각을 첫 베타 평가 뒤 90일까지 저장',
      },
      {
        what: '회원 탈퇴',
        before: '메일로만 삭제 요청(12월 31일부터 앱에서 한다고 예고)',
        after: '앞당겨 시행. 앱에서 바로 탈퇴하고 카카오 연결도 끊음',
      },
      {
        what: '바뀐 내용 안내',
        before: '바뀌기 7일 전에 알림',
        after: '시행일과 함께 알림. AI 기능은 그대로 켜기 7일 전에 알림',
      },
      {
        what: '자주 챙기는 짐',
        before: '저장하지 않음',
        after: '저장한 짐과 추천에서 뺀 짐 이름을 계정에 연결해 저장',
      },
      {
        what: '모의 테스트 여행방 삭제',
        before: '운영자가 직접',
        after: '매일 한 번 자동',
      },
    ],
  },
]

/** 링크로 왔으면 온 화면으로, 주소로 바로 열었으면 사이트 입구로 간다. */
function back() {
  if (router.options.history.state.back) router.back()
  else void router.replace({ name: 'entry' })
}
</script>

<template>
  <PageHeader title="개인정보 처리방침" @back="back" />
  <main class="flex flex-col gap-7 px-5 pt-3.5 pb-safe-7 text-14 break-keep text-ink-2">
    <div class="flex flex-col gap-1">
      <p>RAMON(이하 '운영자')은 나너짐 베타를 운영하면서 아래와 같이 개인정보를 처리해요.</p>
      <p class="text-muted">시행일: {{ effectiveDate }}. 바뀐 내용은 10번에 있어요.</p>
      <p>
        이 날부터 이용 분석(선택)을 더해요. 시행일 전에는 이용 분석 기록을 보내지 않고, 10번에 있는
        바로 앞 버전을 적용해요.
      </p>
      <p>2026년 12월 23일에 AI 기능을 켰어요. 약속한 7일 전 안내를 하지 못해 뒤늦게 알려드려요.</p>
    </div>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">1. 무엇을, 왜 저장하나요?</h2>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>
          카카오가 발급한 사용자 번호: 로그인할 때 카카오에서 받아, 같은 계정인지 확인해요. 카카오
          이름과 프로필 사진은 저장하지 않아요. 회원 탈퇴를 하면 이 번호를 카카오에 보내 나너짐과의
          연결을 끊어요.
        </li>
        <li>
          카카오계정 이메일(선택): 로그인할 때 제공에 동의한 경우에만 받아요. 내 계정에서 로그인한
          계정을 확인할 수 있도록 로그인 세션이 끝날 때까지 보관해요.
        </li>
        <li>
          여행방에 입력한 여행지, 일정, 표시 이름, 짐과 수하물, 지출과 분담 내역: 여행 준비와 정산에
          써요.
        </li>
        <li>
          자주 챙기는 짐에 저장한 이름, 수량, 무게, 위치, 추가 정보(배터리 용량, 용기 용량, 날 길이
          등)와 추천에서 뺀 짐 이름: 다음 여행의 짐을 고르고 추천할 때 써요. 계정에 연결해 저장하고
          다른 멤버에게 보이지 않아요.
        </li>
        <li>
          참여, 짐 확정, 나가기를 한 시각과 홈을 마지막으로 연 시각: 여행방 상태를 보여 주고 보관
          기간을 계산해요.
        </li>
        <li>
          로그인 쿠키와 접속·오류 기록(IP 주소, 접속 시각, 브라우저 종류, 요청한 주소): 로그인을
          유지하고 장애를 찾는 데 써요.
        </li>
        <li>
          의견의 종류와 내용, 보던 화면 이름, 앱 버전, 보낸 시각: 오류를 고치고 서비스를 개선하는 데
          써요. 의견을 보낼 때만 계정 번호와 연결해 저장하고, 보내지 않아도 나너짐을 쓸 수 있어요.
        </li>
      </ul>
      <p>
        위 정보는 서비스를 제공하는 데 필요해서 동의를 따로 받지 않고 처리해요(개인정보 보호법
        제15조 제1항 제4호). 접속·오류 기록과 의견은 서비스를 안정적으로 운영하고 개선하려고
        처리해요(같은 항 제6호).
      </p>
      <p>
        이용 분석(선택): 어떤 기능이 쓰이고 어디에서 막히는지 알아보고 서비스를 개선하는 데 써요. 내
        계정에서 동의한 탭에서만 기록을 보내고, 동의를 근거로 처리해요(개인정보 보호법 제15조 제1항
        제1호). 동의하지 않아도 모든 기능을 쓸 수 있어요. 보내는 정보는 4번의 PostHog에 있어요.
      </p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">2. 누가 볼 수 있나요?</h2>
      <p>
        초대 링크를 가진 사람은 참여하기 전에도 여행지와 날짜를 볼 수 있어요. 같은 방 멤버는 공유한
        짐과 정산 내역을 볼 수 있어요. 비공개 짐의 내용은 다른 멤버에게 보이지 않고 합계에만
        들어가요.
      </p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">3. 얼마나 보관하나요?</h2>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>
          여행방 기록: 여행방 홈을 마지막으로 열거나 내용을 고친 날부터 1년. 방을 나가도 기록은
          남아요. 회원 탈퇴를 하면 표시 이름, 개인 짐, 필수 짐 체크, 수하물은 바로 지워요. 공용 짐과
          지출은 '탈퇴한 멤버'의 기록으로 방과 함께 남아요.
        </li>
        <li>
          자주 챙기는 짐: 직접 지우거나 회원 탈퇴를 할 때까지. 추천에서 뺀 짐 이름은 회원 탈퇴를 할
          때까지. 탈퇴하지 않아도 계정 번호가 지워지면 함께 지워요.
        </li>
        <li>닫힌 여행방: 닫힌 날부터 30일</li>
        <li>모의 테스트 여행방: 모의 테스트가 끝난 날부터 14일</li>
        <li>
          계정 번호: 회원 탈퇴를 할 때까지. 탈퇴하지 않으면 남은 여행방 기록이 모두 지워지고 로그인
          상태도 끝날 때까지
        </li>
        <li>로그인 상태: 마지막 사용일부터 30일. 회원 탈퇴를 하면 모든 기기에서 바로 끝나요.</li>
        <li>AI가 만든 추천 결과: 만든 날부터 90일. 계정과 연결하지 않아요.</li>
        <li>
          접속·오류 기록: 30일. 탈퇴한 계정의 내부 번호도 30일 동안 남겨, 백업을 되살렸을 때 다시
          지우는 데만 써요.
        </li>
        <li>
          접속 시각과 IP 주소는 따로 나눠 3개월 보관해요. 회원 탈퇴를 해도 이 기간에는 남아요.
          통신비밀보호법 제15조의2와 같은 법 시행령 제41조에 따른 보관이고, 법에 따른 요청에 답할
          때만 봐요.
        </li>
        <li>의견: 첫 베타 평가를 마친 날부터 90일. 그 전에 계정 번호가 지워지면 함께 지워요.</li>
        <li>이용 분석 기록: PostHog가 받은 날부터 6개월. 지우는 데 걸리는 시간은 아래에 있어요.</li>
        <li>삭제 요청 메일과 처리 기록: 처리를 마친 날부터 6개월</li>
      </ul>
      <p>
        기간이 지난 여행방(모의 테스트 포함), 계정, 추천 결과, 접속 기록은 매일 한 번 자동으로
        지워요. 의견과 메일은 운영자가 직접 지워요. 백업 파일에는 남아 있다가 백업을 만든 날부터 5일
        안에 지워져요.
      </p>
      <p>
        이용 분석 기록은 운영자가 매달 초에 그달 안에 6개월이 되는 것까지 PostHog에 삭제를 요청해요.
        PostHog가 검토한 뒤 한 주 단위로 지워서 6개월보다 몇 주 늦어질 수 있어요. PostHog의 백업에는
        지운 뒤에도 2주쯤 더 남아요.
      </p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">4. 외부 업체와 해외 보관</h2>
      <p>
        아래 업체에 일을 맡겨요. Oracle Cloud, OpenAI, PostHog는 해외에서 정보를 처리해요. 다른
        회사나 사람에게 팔거나 넘기지 않아요. 카카오에는 회원 탈퇴를 할 때 연결을 끊으려고, 카카오가
        발급한 사용자 번호를 보내요.
      </p>
      <h3 class="pt-1 font-bold text-ink">Oracle Cloud</h3>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>맡기는 일: 서버, 데이터베이스, 백업 보관</li>
        <li>보내는 정보: 1번의 정보 중 이용 분석을 뺀 모든 정보</li>
        <li>
          국가, 시기, 방법: 일본(도쿄). 서비스를 쓸 때마다 암호화된 통신으로 보내요. 고객 지원, 장애
          대응, 복구에 필요하면 Oracle이 다른 나라에서 접근할 수 있어요.
        </li>
        <li>보관 기간: 3번의 기간</li>
        <li>
          연락처: Oracle Corporation, Global Data Protection Officer ·
          <a
            href="https://www.oracle.com/kr/legal/data-privacy-inquiry-form/"
            target="_blank"
            rel="noopener"
            class="py-3 text-brand underline"
            >문의 양식</a
          >
        </li>
        <li>근거: 서비스 제공에 필요한 위탁·보관(개인정보 보호법 제28조의8 제1항 제3호)</li>
        <li>
          거부 방법: 여행방을 만들거나 참여하지 않으면 돼요. 이미 쓰고 있다면 6번으로 삭제나 처리
          정지를 요청해 주세요. 거부하면 나너짐을 쓸 수 없어요.
        </li>
      </ul>
      <h3 class="pt-1 font-bold text-ink">OpenAI</h3>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>맡기는 일: 여행지별 짐 추천, 물품명 분석, 사진 속 준비물 찾기</li>
        <li>보내는 정보: 5번에 적은 정보</li>
        <li>
          국가, 시기, 방법: 미국. 5번에 적은 때마다 암호화된 통신으로 보내요. OpenAI가 일을 맡긴
          업체를 통해 다른 나라에서도 처리될 수 있어요.
          <a
            href="https://openai.com/policies/sub-processor-list/"
            target="_blank"
            rel="noopener"
            class="py-3 text-brand underline"
            >업체와 나라 목록</a
          >
        </li>
        <li>
          보관 기간: 응답을 저장하지 않도록 요청해요. 그래도 오남용을 막는 기록에는 보낸 정보와
          응답이 최대 30일 남을 수 있어요. 법에 따라 필요하거나 피해를 막아야 할 때는 더 오래 보관할
          수 있어요. 아동 성착취물로 의심되는 사진은 사람이 확인하려고 따로 보관해요.
        </li>
        <li>
          연락처: OpenAI OpCo, LLC, Data Protection Officer ·
          <a href="mailto:privacy@openai.com" class="py-3 text-brand underline"
            >privacy@openai.com</a
          >
        </li>
        <li>
          근거: 서비스 제공에 필요한 위탁(개인정보 보호법 제28조의8 제1항 제3호). 물품명과 사진은
          허용했을 때만 보내요.
        </li>
        <li>
          거부 방법: 여행방 만들기에서 ‘다음’을 누르지 않으면 여행지를 보내지 않아요. 이 경우 새
          여행방을 만들 수 없어요. 물품명과 사진은 내 계정 → AI 전송 설정에서 끌 수 있고, 꺼도 짐을
          직접 입력할 수 있어요.
        </li>
      </ul>
      <p>
        2026년 12월 23일부터 24일에 문안을 다시 고치기 전까지는 SSAFY GMS를 거쳐 OpenAI로 보냈어요.
        SSAFY GMS의 처리 국가와 기록 보관 기간은 확인하지 못했어요. 이때 보낸 정보는 6번의
        운영자에게 문의해 주세요.
      </p>
      <h3 class="pt-1 font-bold text-ink">PostHog</h3>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>맡기는 일: 이용 분석 기록의 저장과 집계</li>
        <li>
          보내는 정보: 동의할 때마다 새로 만드는 무작위 가명 번호, 쓰거나 본 기능의 이름(초대,
          로그인, 여행방 만들기와 참여, 짐 추천과 품목 찾기, 짐 추가·수정·삭제·체크·확정, 담당과
          자동 분배, 수하물, 지출과 정산, 의견 보내기, 사진으로 짐 확인), 짐을 작성한 시간(초),
          사진으로 체크한 짐 수, 여행방이 실제 여행인지 모의 테스트인지, 앱 버전. PostHog가 받은
          시각도 함께 남아요.
        </li>
        <li>
          보내지 않는 정보: 이름, 이메일, 계정 번호, 여행방 번호와 초대 주소, 여행지와 날짜, 짐
          이름, 금액, 의견 내용, 사진, 화면 녹화와 전체 클릭 기록
        </li>
        <li>
          IP 주소와 브라우저 종류는 통신하는 과정에서 PostHog에 전달돼요. IP 주소는 기록에 저장하지
          않도록 요청해요.
        </li>
        <li>
          국가, 시기, 방법: 미국. 동의한 탭에서 위 기능을 쓸 때마다 암호화된 통신으로 보내요.
          PostHog가 일을 맡긴 업체를 통해 독일, 프랑스 등 다른 나라에서도 처리될 수 있어요.
          <a
            href="https://posthog.com/subprocessors"
            target="_blank"
            rel="noopener"
            class="py-3 text-brand underline"
            >업체와 나라 목록</a
          >
        </li>
        <li>보관 기간: 3번의 이용 분석 기록과 같아요.</li>
        <li>
          연락처: PostHog, Inc. ·
          <a href="mailto:privacy@posthog.com" class="py-3 text-brand underline"
            >privacy@posthog.com</a
          >
        </li>
        <li>근거: 동의(개인정보 보호법 제28조의8 제1항 제1호)</li>
        <li>
          거부 방법: 내 계정의 이용 분석에서 동의하지 않으면 보내지 않아요. 동의한 뒤에 같은 곳에서
          끄면 그 탭에서 바로 멈춰요. 다른 탭에서도 동의했거나 동의한 탭을 복제했다면 그 탭에서 따로
          꺼 주세요. 로그아웃하거나 회원 탈퇴를 하면 같은 브라우저의 모든 탭에서 멈춰요. 거부해도
          나너짐의 모든 기능을 쓸 수 있어요.
        </li>
      </ul>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">5. AI에는 무엇을 보내나요?</h2>
      <p>
        여행지별 짐 추천: 여행방 만들기에서 ‘다음’을 누르면 기존 추천이 없을 때 여행지,
        국내선·국제선 여부, 출발 월을 보내요. 여행지에는 이름이나 예약번호를 적지 마세요.
      </p>
      <p>
        여행지 전송은 물품명 설정과 별개예요. 전송을 원하지 않으면 ‘다음’을 누르지 마세요. 이 경우
        새 여행방을 만들 수 없어요.
      </p>
      <p>
        물품명 분석: 허용하면 사전이나 기존 결과로 찾지 못한 짐 이름을 보내 비슷한 품목과 예상
        무게를 찾아요. 내 계정 → AI 전송 설정에서 ‘물품명 자동 분석’을 꺼도 직접 입력할 수 있어요.
      </p>
      <p>
        사진으로 짐 확인: 허용한 뒤 매번 전송을 확인한 사진 한 장을 보내 준비물의 종류와 수량을
        찾아요. 얼굴이나 신분증이 찍히지 않게 해 주세요. 전송하지 않아도 짐을 직접 체크할 수 있어요.
      </p>
      <p>
        나너짐은 사진을 메모리에서 처리하고 사진을 파일로 보관하지 않아요. 파일 이름과 촬영 위치 등
        부가 정보를 제거한 뒤 이미지만 보내요. 외부 업체의 기록 보관은 4번을 참고해 주세요.
      </p>
      <p>계정 번호, 정확한 여행 날짜, 지출 내역도 AI 요청에 넣지 않아요.</p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">6. 내 정보를 확인하거나 지우고 싶어요</h2>
      <p>
        앱의 '내 계정 → 회원 탈퇴'에서 바로 지울 수 있어요. 이때 카카오에도 나너짐과의 연결을 끊어
        달라고 요청해요.
      </p>
      <p>
        짐 이름이나 지출 제목에 직접 쓴 이름은 탈퇴해도 지워지지 않아요. 이 이름이나 일부 기록만
        지우고 싶거나 로그인할 수 없으면
        <a href="mailto:haram8009@gmail.com" class="py-3 text-brand underline"
          >haram8009@gmail.com</a
        >으로 원하는 처리(열람, 수정, 삭제, 처리 정지)와 대상 여행방을 알려 주세요. 로그인하지
        않아도 요청할 수 있어요. 위임장을 받은 대리인과 만 14세 미만 아동의 법정대리인도 요청할 수
        있어요.
      </p>
      <p>
        3일 안에 접수를 알리고, 본인 확인을 포함해 요청받은 날부터 10일 안에 결과를 알려 드려요.
        요청대로 할 수 없는 내용이 있으면 이유와 이의를 제기할 방법도 알려 드려요. 비밀번호, 인증
        코드, 초대 링크, 결제 내역은 보내지 마세요.
      </p>
      <p>
        함께 정산한 지출은 다른 멤버의 계산이 달라지지 않게 금액만 남기고 이름은 지워요. 회원 탈퇴를
        했으면 '탈퇴한 멤버'로, 메일로 여행방 하나의 기록만 지웠으면 '나간 멤버'로 보여요.
      </p>
      <p>
        남은 지출과 공용 짐은 다른 멤버가 정산과 여행 준비를 마치는 데 필요해서 여행방이 지워질
        때까지 보관해요(개인정보 보호법 제15조 제1항 제6호). 이름을 지워도 같은 방 멤버는 금액이나
        상황으로 누구인지 짐작할 수 있어요. 이 기록도 지우고 싶으면 메일로 알려 주세요.
      </p>
      <p>
        이용 분석 기록은 계정과 연결하지 않아요. 그래서 운영자가 가명 번호만으로는 누구의 기록인지
        알 수 없고, 한 사람의 기록만 골라 지우기 어려워요. 동의를 끄거나 회원 탈퇴를 하면 더 보내지
        않지만, 이미 보낸 기록은 바로 지워지지 않고 3번의 기간이 지나면 지워요.
      </p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">7. 안전하게 지키는 방법</h2>
      <p>통신을 암호화하고, 데이터베이스와 백업은 운영자만 볼 수 있게 제한해요.</p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">8. 쿠키와 브라우저 저장소</h2>
      <p>
        로그인을 유지하고 요청이 이 앱에서 온 것인지 확인하는 쿠키를 써요. 작성 중인 여행방과 의견,
        안내를 봤는지, 방장이 바뀌었는지는 쓰는 기기의 브라우저에만 저장해요. 브라우저 설정에서
        쿠키를 막거나 사이트 데이터를 지울 수 있어요. 쿠키를 막으면 로그인할 수 없어요. 광고나
        분석용 쿠키는 쓰지 않아요.
      </p>
      <p>
        이용 분석에 동의하면 가명 번호를 그 탭의 저장소에, 로그아웃을 다른 탭에 알리는 데 쓰는
        무작위 표시를 브라우저 저장소에 둬요. 가명 번호는 동의를 끄거나 로그아웃하거나 회원 탈퇴를
        할 때 지우고, 무작위 표시는 로그아웃하거나 회원 탈퇴를 할 때 지워요. 이 표시는 PostHog로
        보내지 않아요.
      </p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">9. 책임자와 문의</h2>
      <p>
        개인정보 보호책임자: 이하람 ·
        <a href="mailto:haram8009@gmail.com" class="py-3 text-brand underline"
          >haram8009@gmail.com</a
        >
      </p>
      <p>운영자의 답으로 해결되지 않으면 아래 기관에서 상담하거나 도움을 받을 수 있어요.</p>
      <ul>
        <li>
          <a
            href="https://www.kopico.go.kr"
            target="_blank"
            rel="noopener"
            class="inline-flex min-h-11 items-center text-brand underline"
            >개인정보 분쟁조정위원회</a
          >: 국번 없이 1833-6972
        </li>
        <li>
          <a
            href="https://privacy.kisa.or.kr"
            target="_blank"
            rel="noopener"
            class="inline-flex min-h-11 items-center text-brand underline"
            >개인정보침해 신고센터</a
          >: 국번 없이 118
        </li>
      </ul>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">10. 바뀐 내용과 이전 버전</h2>
      <p>내용이 바뀌면 시행일과 바뀐 내용을 이 화면에서 알려요.</p>
      <template v-for="change in changes" :key="change.title">
        <h3 class="pt-1 font-bold text-ink">{{ change.title }}</h3>
        <ul class="flex flex-col gap-3">
          <li v-for="item in change.items" :key="item.what">
            <p class="text-ink">{{ item.what }}</p>
            <dl class="grid grid-cols-[auto_1fr] gap-x-2">
              <dt class="text-muted">전</dt>
              <dd>{{ item.before }}</dd>
              <dt class="text-muted">후</dt>
              <dd>{{ item.after }}</dd>
            </dl>
          </li>
        </ul>
      </template>
      <h3 class="pt-1 font-bold text-ink">이전 버전</h3>
      <ul>
        <li v-for="old in oldPrivacyVersions" :key="old.version">
          <OldPrivacyLink :version="old.version">{{ old.applied }} 적용</OldPrivacyLink>
        </li>
      </ul>
    </section>
  </main>
</template>
