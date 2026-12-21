# OCI 네트워크 Terraform 관리

도쿄 리전 `ap-tokyo-1`의 OCI Resource Manager 스택이 운영 서버의 VCN, 인터넷 게이트웨이, 라우트 테이블, 보안 목록, 서브넷의 상태를 보관한다. 스택 이름은 `naneozim-network-tf`로 한다. 백업 스택([oci-backup](../oci-backup/README.md))과 같은 방식으로 인증과 상태는 OCI에서 관리한다.

열린 ingress는 [main.tf](main.tf)의 `oci_core_security_list.production`에서 본다.

| 포트 | 출발지 | 용도 |
|---|---|---|
| TCP 22 | 스택 변수 `ssh_source_cidrs` | 배포와 운영 감시 SSH(GitHub 호스팅 러너), 관리자 접속 |
| TCP 80·443 | 모든 곳 | 호스트 Caddy의 HTTPS와 인증서 발급([#58](https://github.com/haram8009/naneozim/issues/58)) |
| UDP 443 | 모든 곳 | HTTP/3(QUIC) |
| ICMP 3/4, ICMP 3 | 모든 곳, VCN 안 | OCI 기본 보안 목록의 경로 MTU 발견과 도달 불가 알림 |

같은 서버를 쓰는 다른 프로젝트의 포트(8080·18080)는 보안 목록에서 열지 않는다. egress는 모든 곳으로 연다. 호스트 방화벽(`/etc/iptables/rules.v4`)은 이 구성 밖이다.

## 스택 변수

공개 저장소라서 OCID, 가용성 도메인 이름, SSH 허용 IP는 파일에 넣지 않고 스택 변수로 둔다.

| 변수 | 값 |
|---|---|
| `compartment_ocid` | 네트워크와 인스턴스가 있는 컴파트먼트 OCID(루트면 테넌시 OCID) |
| `ssh_source_cidrs` | 지금 SSH 규칙의 출발지 목록. 예: `["0.0.0.0/0"]` |
| `manage_reserved_public_ip` | 공인 IP가 예약 IP면 `true`. 임시 IP면 `false`(기본) |
| `production_private_ip_ocid` | 예약 IP일 때 그 IP가 붙은 사설 IP OCID |
| `manage_instance` | 인스턴스도 가져오면 `true`. 기본 `false` |
| `instance_availability_domain` | 인스턴스를 가져올 때 가용성 도메인 이름 |

## 최초 인수

OCI Resource Manager의 Terraform 1.5.x는 import ID에 변수를 쓸 수 없다. 인증된 OCI 작업 환경(Cloud Shell 등)에서 아래 키가 든 비공개 JSON을 만들고 import 파일을 만든다. 작업 디렉터리와 생성 파일은 공개 저장소 밖에 둔다.

```json
{
  "vcn_ocid": "ocid1.vcn...",
  "internet_gateway_ocid": "ocid1.internetgateway...",
  "route_table_ocid": "ocid1.routetable...",
  "security_list_ocid": "ocid1.securitylist...",
  "subnet_ocid": "ocid1.subnet...",
  "reserved_public_ip_ocid": "ocid1.publicip... (예약 IP일 때만)",
  "instance_ocid": "ocid1.instance... (인스턴스를 가져올 때만)"
}
```

```bash
umask 077
python3 prepare-import.py variables.json imports.generated.tf
terraform fmt -check main.tf imports.generated.tf
zip config.zip main.tf imports.generated.tf
```

선택 키를 넣으면 짝인 스택 변수(`manage_reserved_public_ip`, `manage_instance`)도 `true`로 둔다. 어긋나면 import 대상이 없어 계획이 실패한다.

1. 콘솔에서 운영 인스턴스의 VNIC이 쓰는 서브넷과, 그 서브넷의 라우트 테이블·보안 목록을 확인한다. 보안 목록이 둘 이상이거나 VNIC에 NSG가 붙어 있으면 이 구성에 먼저 추가한다.
2. `config.zip`으로 스택을 만들고 변수를 넣은 뒤 계획을 실행한다.
3. 계획에는 import만 있어야 한다. 생성·변경·삭제가 하나라도 있으면 적용하지 않는다. 규칙 설명(`description`)이나 ICMP 코드처럼 콘솔 값과 다른 곳을 [main.tf](main.tf)에서 고쳐 PR로 반영하고 다시 계획한다.
4. 인스턴스를 가져올 때 교체(`must be replaced`)가 나오면 `prevent_destroy`가 계획을 오류로 멈춘다. 도쿄 A1은 자리가 모자라 다시 만들지 못할 수 있으므로 원인을 고치기 전에는 적용하지 않는다.
5. 계획을 적용하고, 다시 계획해 `No changes`를 확인한다.
6. 공개 HTTPS 홈과 `/api/actuator/health`가 200인지, 배포 SSH가 되는지 확인한다.
7. 인수가 끝나면 스택 구성에서 `imports.generated.tf`를 뺀 `main.tf`만 올린다. 남겨 두어도 이미 상태에 있는 리소스는 다시 가져오지 않는다.

공인 IP가 임시 IP면 VNIC에 딸린 값이라 가져오지 않는다. 인스턴스를 멈췄다 켜도 유지되지만 인스턴스를 다시 만들거나 VNIC에서 떼면 바뀐다. 예약 IP로 바꾸면 DuckDNS A 레코드도 같이 바꾼다.

## 변경 절차

인바운드 규칙을 열거나 닫는 일은 콘솔에서 하지 않고 이 디렉터리를 고친다.

1. [main.tf](main.tf)을 고친 PR을 연다. PR CI의 `terraform-ci`가 `fmt`와 `validate`를 검사한다.
2. PR 브랜치의 `main.tf`로 스택 구성을 바꾸고 계획을 실행한다. 계획의 차이가 PR의 의도와 같은지 PR에 적는다. 삭제나 교체가 있으면 적용하지 않는다.
3. 리뷰 뒤 같은 구성으로 적용한다.
4. 다시 계획해 `No changes`를 확인하고, 공개 HTTPS 홈·`/api/actuator/health`와 배포 SSH를 확인한다.
5. PR을 머지한다. 적용한 구성과 main이 어긋나지 않게 적용과 머지 사이에 다른 네트워크 변경을 넣지 않는다.

콘솔에서 급히 바꿨다면 같은 내용을 PR로 옮기고, 스택 계획이 `No changes`인지 확인한다.
