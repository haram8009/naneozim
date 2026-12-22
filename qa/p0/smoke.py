"""합성 파일로만 실행하는 데스크톱 진단. 실기기 결과와 분리한다."""
from pathlib import Path
from sys import argv
from playwright.sync_api import sync_playwright

root = Path(argv[1]).resolve()
with sync_playwright() as pw:
    browser = pw.chromium.launch(channel="chrome")
    page = browser.new_page(viewport={"width": 360, "height": 760})
    requests = []
    page.on("request", lambda req: requests.append(req.url))
    page.set_content("<main>합성 여행</main>")
    page.add_script_tag(path=root / "site/p0.js")
    page.locator("summary").click()
    gallery = page.locator("input:not([capture])")
    assert page.locator("input[capture=environment]").count() == 1
    for name, size in [("base.jpg", "800×600"), ("rotate.jpg", "800×600"),
                       ("large.jpg", "1600×1200"), ("base.heic", None)]:
        gallery.set_input_files(root / "samples" / name)
        page.wait_for_function("document.querySelector('output').textContent.includes('결과')")
        result = page.locator("output").inner_text()
        print(name, result)
        if size:
            assert page.locator("canvas").is_visible()
            assert page.locator("canvas").evaluate(
                "c => c.width + '×' + c.height") == size
            if name != "large.jpg":
                assert page.locator("canvas").evaluate("""c => {
                    const ctx = c.getContext('2d')
                    const [r,g,b] = ctx.getImageData(30,30,1,1).data
                    return r > 230 && g < 25 && b < 25
                }""")
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
    gallery.set_input_files({"name": "broken.jpg", "mimeType": "image/jpeg", "buffer": b"x"})
    page.wait_for_function("document.querySelector('output').textContent.includes('실패')")
    assert page.locator("canvas").is_hidden()
    gallery.dispatch_event("cancel")
    assert "취소" in page.locator("output").inner_text()
    print(browser.version)
    assert all(url.startswith("blob:") for url in requests)
    assert page.locator("main").inner_text() == "합성 여행"
    browser.close()
