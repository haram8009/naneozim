// 서버 Swagger 페이지 설정(#155). index.html 주석 참고
const NOT_IMPLEMENTED = 'x-not-implemented'
const NOT_IMPLEMENTED_LABEL = '[아직 구현 안 됨] '
const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS'])
const HTTP_METHODS = ['get', 'put', 'post', 'delete', 'options', 'head', 'patch', 'trace']

function readCookie(name) {
  const prefix = `${name}=`
  const found = document.cookie.split('; ').find((part) => part.startsWith(prefix))
  return found ? decodeURIComponent(found.slice(prefix.length)) : null
}

// 아직 구현하지 않은 operation은 숨기지 않고 summary 앞에 표시를 단다
function labelNotImplemented(spec) {
  for (const path of Object.values(spec.paths ?? {})) {
    for (const method of HTTP_METHODS) {
      const operation = path[method]
      if (operation && operation[NOT_IMPLEMENTED] === true) {
        operation.summary = NOT_IMPLEMENTED_LABEL + (operation.summary ?? '')
      }
    }
  }
  return spec
}

// 바꾸는 요청에 CSRF 헤더를 붙인다. 쿠키 경로가 /라 /docs/에서도 읽힌다
function addCsrfHeader(request) {
  if (!SAFE_METHODS.has((request.method ?? 'GET').toUpperCase())) {
    const token = readCookie('XSRF-TOKEN')
    if (token) request.headers['X-XSRF-TOKEN'] = token
  }
  return request
}

window.onload = async () => {
  const response = await fetch('openapi.yaml', { cache: 'no-cache' })
  const spec = labelNotImplemented(window.jsyaml.load(await response.text()))
  window.ui = SwaggerUIBundle({
    spec,
    dom_id: '#swagger-ui',
    deepLinking: true,
    requestInterceptor: addCsrfHeader,
  })
}
