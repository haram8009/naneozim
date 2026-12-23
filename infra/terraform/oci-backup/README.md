# OCI 백업 리소스 Terraform 관리

도쿄 리전 `ap-tokyo-1`의 OCI Resource Manager 스택 `naneozim-postgres-backup-tf`가 상태를 보관한다. 스택 변수에는 테넌시와 운영 인스턴스, 기존 IAM 리소스의 OCID 및 Object Storage 네임스페이스를 설정한다. 인증과 상태는 OCI에서 관리한다.

이 구성은 운영 백업의 비공개 버킷, 객체 3일 만료 정책, 업로드용 Dynamic Group 및 IAM 정책을 관리한다. 서버의 systemd 백업 서비스와 타이머가 덤프 생성 및 업로드를 맡는다. 복원 검증은 백업 파일 한 개에 대해 임시 읽기 권한을 사용한다.

## 최초 인수

OCI Resource Manager의 Terraform 1.5.x는 import ID에 변수를 사용할 수 없다. 인증된 OCI 작업 환경에서 `namespace`, `dynamic_group_ocid`, `policy_ocid`가 든 비공개 JSON을 준비하고 아래 명령으로 import 파일을 만든다. 작업 디렉터리와 생성 파일은 공개 저장소 밖에 보관한다.

```bash
umask 077
python3 prepare-import.py variables.json imports.generated.tf
terraform fmt imports.generated.tf
terraform fmt -check
zip config.zip main.tf imports.generated.tf
```

스택의 Terraform 변수는 `tenancy_ocid`, `namespace`, `production_instance_ocid`를 사용한다. 처음에는 네 리소스의 import 계획을 저장하고 그 계획을 적용한다. 적용 후 재실행한 계획에서 차이가 없는지 확인한다.

## 변경 검토

Terraform 파일만 바뀐 PR에서는 별도 Terraform 검사에서 `fmt`와 `validate`를 실행한다. 운영 변경의 계획과 적용은 OCI Resource Manager 스택에서 실행한다.

1. 이 디렉터리의 Terraform 설정을 버전 관리하고, 대상 스택에서 계획을 실행한다.
2. 운영 데이터에 영향을 주는 버킷, 보관 기간, 권한 변경을 확인한다. 기존 환경의 최초 인수 계획에는 네 리소스의 import만 있어야 한다.
3. 계획과 같은 구성으로 적용하고, 후속 계획에서 적용 결과를 확인한다.
4. 변경이 백업 경로나 권한에 영향을 주었다면 운영 서비스로 덤프를 한 번 올리고, 버킷의 파일을 별도 PostgreSQL에 복원한다. [복원 절차](../../README.md#postgresql-외부-백업과-복원)
