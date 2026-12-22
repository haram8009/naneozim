// QA 복사본 전용. 파일, 주소, 계정 정보는 기록하거나 전송하지 않는다.
;(() => {
  const panel = document.createElement('details')
  panel.style.cssText =
    'position:fixed;top:10%;right:0;z-index:2147483647;background:white;color:black;max-width:90vw;max-height:80vh;overflow:auto;padding:8px;overflow-wrap:anywhere'
  panel.innerHTML = `
    <summary>QA · 합성 사진만</summary>
    <p>실행 모드 · ${matchMedia('(display-mode: standalone)').matches ? 'standalone' : '기타'}</p>
    <label>촬영 <input type="file" accept="image/*" capture="environment"></label><br>
    <label>갤러리 <input type="file" accept="image/*"></label><br>
    <button type="button">지우기</button>
    <output aria-live="polite"></output>
    <canvas hidden style="max-width:100%"></canvas>`
  document.body.append(panel)
  const canvas = panel.querySelector('canvas')
  const status = panel.querySelector('output')
  let sequence = 0
  function clear(message) {
    sequence++
    canvas.hidden = true
    canvas.width = canvas.height = 0
    status.textContent = message
  }
  panel.querySelector('button').onclick = () => clear('')
  for (const input of panel.querySelectorAll('input')) {
    input.style.maxWidth = '100%'
    input.oncancel = () => clear('취소')
    input.onchange = async () => {
      const file = input.files[0]
      input.value = ''
      if (!file) return clear('취소')
      const info = `${file.type || '형식 미상'} ${file.size} B`
      clear(info + ' 처리 중')
      const current = sequence
      const image = new Image()
      const url = URL.createObjectURL(file)
      try {
        image.src = url
        await image.decode()
        if (current !== sequence) return
        const { naturalWidth: w, naturalHeight: h } = image
        const ratio = Math.min(1, 1600 / Math.max(w, h))
        canvas.width = Math.max(1, Math.round(w * ratio))
        canvas.height = Math.max(1, Math.round(h * ratio))
        canvas
          .getContext('2d')
          .drawImage(image, 0, 0, canvas.width, canvas.height)
        const jpeg = await new Promise((resolve) =>
          canvas.toBlob(resolve, 'image/jpeg', 0.85),
        )
        if (!jpeg || jpeg.type !== 'image/jpeg') throw new Error()
        if (current !== sequence) return
        canvas.hidden = false
        status.textContent = `결과 ${info} ${w}×${h} → ${canvas.width}×${canvas.height} JPEG ${jpeg.size} B`
      } catch {
        if (current === sequence) clear(`결과 ${info} 변환 실패`)
      } finally {
        URL.revokeObjectURL(url)
      }
    }
  }
})()
