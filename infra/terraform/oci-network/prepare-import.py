"""Generate Terraform 1.5-compatible import blocks for the production network from a private OCI input file."""

import argparse
import json
import sys
from pathlib import Path

# 입력 JSON 키, Terraform 주소, OCID 종류. 선택 항목은 키가 없으면 import 블록을 만들지 않는다.
REQUIRED = [
    ("vcn_ocid", "oci_core_vcn.production", "vcn"),
    ("internet_gateway_ocid", "oci_core_internet_gateway.production", "internetgateway"),
    ("route_table_ocid", "oci_core_route_table.production", "routetable"),
    ("security_list_ocid", "oci_core_security_list.production", "securitylist"),
    ("subnet_ocid", "oci_core_subnet.production", "subnet"),
]
OPTIONAL = [
    ("reserved_public_ip_ocid", "oci_core_public_ip.production[0]", "publicip"),
    ("instance_ocid", "oci_core_instance.production[0]", "instance"),
]


def build_imports(values):
    missing = [key for key, _, _ in REQUIRED if not values.get(key)]
    if missing:
        raise ValueError(f"missing keys: {', '.join(missing)}")

    resources = {}
    for key, address, kind in REQUIRED + OPTIONAL:
        resource_id = values.get(key)
        if not resource_id:
            continue
        if not resource_id.startswith(f"ocid1.{kind}."):
            raise ValueError(f"{key} must be an ocid1.{kind}.* OCID")
        resources[address] = resource_id

    return "\n".join(
        f"import {{\n  to = {address}\n  id = {json.dumps(resource_id)}\n}}\n"
        for address, resource_id in resources.items()
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path, help="JSON with existing network resource OCIDs")
    parser.add_argument("output", type=Path, help="Path for the generated Terraform import blocks")
    args = parser.parse_args()

    try:
        content = build_imports(json.loads(args.inputs.read_text()))
    except ValueError as error:
        sys.exit(f"prepare-import: {error}")
    args.output.write_text(content)


if __name__ == "__main__":
    main()
