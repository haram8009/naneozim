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

variable "tenancy_ocid" {
  type = string
}

variable "namespace" {
  type = string
}

variable "production_instance_ocid" {
  type = string
}

locals {
  bucket_name        = "naneozim-postgres-backup"
  object_prefix      = "naneozim/postgres/"
  dynamic_group_name = "naneozim-backup-instance"
}

resource "oci_objectstorage_bucket" "postgres_backup" {
  compartment_id = var.tenancy_ocid
  namespace      = var.namespace
  name           = local.bucket_name
  access_type    = "NoPublicAccess"
  storage_tier   = "Standard"

  lifecycle {
    prevent_destroy = true
  }
}

resource "oci_objectstorage_object_lifecycle_policy" "postgres_backup" {
  namespace = oci_objectstorage_bucket.postgres_backup.namespace
  bucket    = oci_objectstorage_bucket.postgres_backup.name

  # 지운 기록이 백업에서도 5일 안에 사라지게 한다(#501). 만든 시각을 UTC 날짜로 올림해 세고 규칙은 하루에 한 번 돌아, 3일이면 늦어도 5일 안에 지워진다
  rules {
    action      = "DELETE"
    is_enabled  = true
    name        = "expire-postgres-after-3-days"
    target      = "objects"
    time_amount = 3
    time_unit   = "DAYS"

    object_name_filter {
      inclusion_prefixes = [local.object_prefix]
    }
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "oci_identity_dynamic_group" "backup_instance" {
  compartment_id = var.tenancy_ocid
  name           = local.dynamic_group_name
  description    = "Allows only the naneozim production compute instance to submit database backups"
  matching_rule  = "instance.id = '${var.production_instance_ocid}'"

  lifecycle {
    prevent_destroy = true
  }
}

resource "oci_identity_policy" "postgres_backup" {
  compartment_id = var.tenancy_ocid
  name           = local.bucket_name
  description    = "Create-only database backups and lifecycle expiration limited to the backup bucket"

  statements = [
    "Allow dynamic-group ${oci_identity_dynamic_group.backup_instance.name} to manage objects in tenancy where all {target.bucket.name = '${local.bucket_name}', request.permission = 'OBJECT_CREATE'}",
    "Allow service objectstorage-ap-tokyo-1 to manage object-family in tenancy where target.bucket.name = '${local.bucket_name}'",
  ]

  lifecycle {
    prevent_destroy = true
  }
}
