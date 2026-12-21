terraform {
  required_version = ">= 1.5, < 2.0"

  required_providers {
    oci = {
      source  = "oracle/oci"
      version = "= 10.0.0"
    }
  }
}

provider "oci" {
  region = "ap-tokyo-1"
}

# 공개 저장소라 OCID와 접속 허용 IP는 Resource Manager 스택 변수로만 둔다.
# 기존 리소스의 OCID는 prepare-import.py가 만드는 import 파일에만 들어간다.

variable "compartment_ocid" {
  type        = string
  description = "운영 네트워크와 인스턴스가 있는 컴파트먼트(루트면 테넌시) OCID"
}

variable "ssh_source_cidrs" {
  type        = list(string)
  description = "TCP 22를 받는 출발지 CIDR. 배포와 운영 감시가 GitHub 호스팅 러너에서 SSH로 들어온다"

  validation {
    condition     = length(var.ssh_source_cidrs) > 0
    error_message = "SSH 출발지가 비면 배포 SSH가 막힌다. 지금 규칙의 출발지를 그대로 넣는다."
  }
}

variable "manage_reserved_public_ip" {
  type        = bool
  default     = false
  description = "공인 IP가 예약(RESERVED) IP일 때만 true. 임시(EPHEMERAL) IP는 VNIC에 딸려 있어 가져오지 않는다"
}

variable "production_private_ip_ocid" {
  type        = string
  default     = null
  description = "예약 공인 IP가 붙은 운영 VNIC의 기본 사설 IP OCID. manage_reserved_public_ip가 true일 때만 쓴다"
}

variable "manage_instance" {
  type        = bool
  default     = false
  description = "운영 인스턴스도 상태에 넣을 때만 true. 계획에 교체가 나오면 적용하지 않는다"
}

variable "instance_availability_domain" {
  type        = string
  default     = null
  description = "운영 인스턴스의 가용성 도메인 이름(테넌시 접두어 포함). manage_instance가 true일 때만 쓴다"
}

locals {
  anywhere = "0.0.0.0/0"

  # 모든 곳에서 받는 TCP 포트. 호스트 Caddy가 받는다(#58).
  # 같은 서버의 다른 프로젝트 포트(8080·18080)는 보안 목록에서 열지 않는다(2026-12-21 콘솔 확인).
  public_tcp_ports = {
    http  = 80
    https = 443
  }
}

resource "oci_core_vcn" "production" {
  compartment_id = var.compartment_ocid

  lifecycle {
    prevent_destroy = true
  }
}

resource "oci_core_internet_gateway" "production" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.production.id
  enabled        = true

  lifecycle {
    prevent_destroy = true
  }
}

resource "oci_core_route_table" "production" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.production.id

  route_rules {
    destination       = local.anywhere
    destination_type  = "CIDR_BLOCK"
    network_entity_id = oci_core_internet_gateway.production.id
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "oci_core_security_list" "production" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.production.id

  egress_security_rules {
    destination      = local.anywhere
    destination_type = "CIDR_BLOCK"
    protocol         = "all"
    stateless        = false
  }

  dynamic "ingress_security_rules" {
    for_each = toset(var.ssh_source_cidrs)

    content {
      source      = ingress_security_rules.value
      source_type = "CIDR_BLOCK"
      protocol    = "6"
      stateless   = false

      tcp_options {
        min = 22
        max = 22
      }
    }
  }

  dynamic "ingress_security_rules" {
    for_each = local.public_tcp_ports

    content {
      source      = local.anywhere
      source_type = "CIDR_BLOCK"
      protocol    = "6"
      stateless   = false

      tcp_options {
        min = ingress_security_rules.value
        max = ingress_security_rules.value
      }
    }
  }

  # UDP 443: HTTP/3(QUIC). 지금 보안 목록에 있는 규칙이라 그대로 옮긴다.
  ingress_security_rules {
    source      = local.anywhere
    source_type = "CIDR_BLOCK"
    protocol    = "17"
    stateless   = false

    udp_options {
      min = 443
      max = 443
    }
  }

  # OCI 기본 보안 목록의 ICMP 규칙: 경로 MTU 발견(유형 3, 코드 4)과 VCN 안의 도달 불가 알림(유형 3).
  ingress_security_rules {
    source      = local.anywhere
    source_type = "CIDR_BLOCK"
    protocol    = "1"
    stateless   = false

    icmp_options {
      type = 3
      code = 4
    }
  }

  ingress_security_rules {
    source      = oci_core_vcn.production.cidr_blocks[0]
    source_type = "CIDR_BLOCK"
    protocol    = "1"
    stateless   = false

    icmp_options {
      type = 3
    }
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "oci_core_subnet" "production" {
  compartment_id             = var.compartment_ocid
  vcn_id                     = oci_core_vcn.production.id
  route_table_id             = oci_core_route_table.production.id
  security_list_ids          = [oci_core_security_list.production.id]
  prohibit_public_ip_on_vnic = false

  lifecycle {
    prevent_destroy = true
  }
}

resource "oci_core_public_ip" "production" {
  count = var.manage_reserved_public_ip ? 1 : 0

  compartment_id = var.compartment_ocid
  lifetime       = "RESERVED"
  private_ip_id  = var.production_private_ip_ocid

  lifecycle {
    prevent_destroy = true

    precondition {
      condition     = var.production_private_ip_ocid != null
      error_message = "예약 공인 IP를 가져오려면 production_private_ip_ocid를 넣는다. 비우면 IP가 인스턴스에서 떨어진다."
    }
  }
}

# 도쿄 A1은 자리가 모자라 인스턴스를 다시 만들지 못할 수 있다. prevent_destroy가 교체 계획을 오류로 막고,
# 부팅 이미지·메타데이터(SSH 키)·OCPU와 메모리 차이는 Terraform이 고치지 않는다.
resource "oci_core_instance" "production" {
  count = var.manage_instance ? 1 : 0

  availability_domain = var.instance_availability_domain
  compartment_id      = var.compartment_ocid
  shape               = "VM.Standard.A1.Flex"

  lifecycle {
    prevent_destroy = true
    ignore_changes  = [source_details, metadata, shape_config, create_vnic_details]

    precondition {
      condition     = var.instance_availability_domain != null
      error_message = "인스턴스를 가져오려면 instance_availability_domain을 넣는다."
    }
  }
}
