<script setup lang="ts">
import { useRouter } from 'vue-router'
import PageHeader from '@/components/molecules/page-header/PageHeader.vue'

/**
 * 개인정보 처리방침. 로그인 없이 열린다(NT53). 문안의 원본은 docs/plan/privacy-beta.md이고 두 곳을 함께 고친다.
 * 처리하는 정보, 맡기는 업체, 보관 기간이 바뀌면 시행일도 바꾸고 7일 전에 알린다.
 * 운영에서 AI를 켜기 전에 4·5번에 AI 업체와 보내는 정보를 먼저 적는다(log 12/22 '처리방침의 AI 업체').
 */
const router = useRouter()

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
      <p class="text-muted">시행일: 2026년 12월 22일</p>
    </div>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">12월 29일부터 바뀌어요</h2>
      <p>
        앱에서 의견을 보낼 수 있게 돼요. 의견을 보낼 때만 저장하고, 보내지 않아도 나너짐을 쓸 수
        있어요.
      </p>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>
          저장하는 정보: 의견의 종류와 내용, 보던 화면 이름, 앱 버전, 보낸 시각. 누가 보냈는지 알 수
          있게 계정 번호와 연결해요.
        </li>
        <li>
          쓰는 곳: 오류를 고치고 서비스를 개선하는 데 써요(개인정보 보호법 제15조 제1항 제6호).
        </li>
        <li>
          보관 기간: 첫 베타 평가를 마친 날부터 90일. 운영자가 직접 지워요. 그 전에 계정 번호가
          지워지면 의견도 함께 지워요.
        </li>
      </ul>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">12월 31일부터 바뀌어요</h2>
      <p>앱에서 바로 회원 탈퇴를 할 수 있게 돼요. 지금처럼 메일로도 삭제를 요청할 수 있어요.</p>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>
          바로 지우는 정보: 계정과 카카오 사용자 번호, 표시 이름, 개인 짐, 필수 짐 체크, 수하물,
          보낸 의견, 모든 기기의 로그인 상태.
        </li>
        <li>
          남는 정보: 함께 쓴 지출과 공용 짐은 이름 없이 '탈퇴한 멤버'의 기록으로 여행방과 함께
          남아요. 짐 이름이나 지출 제목에 직접 쓴 이름은 지워지지 않으니 메일로 요청해 주세요.
        </li>
        <li>카카오: 탈퇴할 때 카카오에도 나너짐과의 연결을 끊어 달라고 요청해요.</li>
        <li>
          백업: 백업 파일에는 최대 7일 남았다가 지워져요. 탈퇴한 계정의 내부 번호는 30일 동안 따로
          남겨, 백업을 되살렸을 때 다시 지우는 데만 써요.
        </li>
      </ul>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">1. 무엇을, 왜 저장하나요?</h2>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>
          카카오가 발급한 사용자 번호: 같은 계정인지 확인해요. 카카오 이름, 프로필 사진, 이메일은
          저장하지 않아요.
        </li>
        <li>
          여행방에 입력한 여행지, 일정, 표시 이름, 짐과 수하물, 지출과 분담 내역: 여행 준비와 정산에
          써요.
        </li>
        <li>
          참여, 짐 확정, 나가기를 한 시각과 홈을 마지막으로 연 시각: 여행방 상태를 보여 주고 보관
          기간을 계산해요.
        </li>
        <li>
          로그인 쿠키와 접속·오류 기록(IP 주소, 접속 시각, 브라우저 종류, 요청한 주소): 로그인을
          유지하고 장애를 찾는 데 써요.
        </li>
      </ul>
      <p>
        위 정보는 서비스를 제공하는 데 필요해서 동의를 따로 받지 않고 처리해요(개인정보 보호법
        제15조 제1항 제4호). 접속·오류 기록은 서비스를 안정적으로 운영하려고 처리해요(같은 항
        제6호).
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
          남아요.
        </li>
        <li>닫힌 여행방: 닫힌 날부터 30일</li>
        <li>모의 테스트 여행방: 모의 테스트가 끝난 날부터 14일</li>
        <li>계정 번호: 남은 여행방 기록이 모두 지워지고 로그인 상태도 끝날 때까지</li>
        <li>로그인 상태: 마지막 사용일부터 30일</li>
        <li>AI가 만든 추천 결과: 만든 날부터 90일. 계정과 연결하지 않아요.</li>
        <li>접속·오류 기록: 30일</li>
        <li>삭제 요청 메일과 처리 기록: 처리를 마친 날부터 6개월</li>
      </ul>
      <p>
        기간이 지난 여행방, 계정, 추천 결과, 접속 기록은 매일 한 번 자동으로 지워요. 모의 테스트
        여행방과 메일은 운영자가 직접 지워요. 백업 파일에는 남아 있다가 백업을 만든 날부터 7일이
        지나면 지워져요.
      </p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">4. 외부 업체와 해외 보관</h2>
      <p>
        아래 업체에 일을 맡겨요. Oracle Cloud는 해외에서 정보를 처리해요. 다른 회사나 사람에게
        팔거나 넘기지 않아요.
      </p>
      <h3 class="pt-1 font-bold text-ink">Oracle Cloud</h3>
      <ul class="flex list-disc flex-col gap-1.5 pl-5">
        <li>맡기는 일: 서버, 데이터베이스, 백업 보관</li>
        <li>보내는 정보: 1번의 모든 정보</li>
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
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">5. AI에는 무엇을 보내나요?</h2>
      <p>
        지금은 AI로 보내는 정보가 없어요. AI 기능을 켜게 되면 보내는 정보와 맡기는 업체를 여기에
        적고 7일 전에 알릴게요.
      </p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">6. 내 정보를 확인하거나 지우고 싶어요</h2>
      <p>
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
        함께 정산한 지출은 다른 멤버의 계산이 달라지지 않게 금액만 남기고 이름은 '나간 멤버'로
        바꿔요.
      </p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">7. 안전하게 지키는 방법</h2>
      <p>통신을 암호화하고, 데이터베이스와 백업은 운영자만 볼 수 있게 제한해요.</p>
    </section>
    <section class="flex flex-col gap-3">
      <h2 class="text-16 font-bold text-ink">8. 쿠키와 브라우저 저장소</h2>
      <p>
        로그인을 유지하고 요청이 이 앱에서 온 것인지 확인하는 쿠키를 써요. 작성 중인 여행방, 안내를
        봤는지, 방장이 바뀌었는지는 쓰는 기기의 브라우저에만 저장해요. 브라우저 설정에서 쿠키를
        막거나 사이트 데이터를 지울 수 있어요. 쿠키를 막으면 로그인할 수 없어요. 광고나 분석용
        쿠키는 쓰지 않아요.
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
      <p>내용이 바뀌면 시행 7일 전에 이 화면에서 알려요.</p>
    </section>
  </main>
</template>
