"""Generate Terraform 1.5-compatible import blocks from a private OCI input file."""

import argparse
import json
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path, help="JSON with OCI namespace and existing resource OCIDs")
    parser.add_argument("output", type=Path, help="Path for the generated Terraform import blocks")
    args = parser.parse_args()

    values = json.loads(args.inputs.read_text())
    bucket_id = f"n/{values['namespace']}/b/naneozim-postgres-backup"
    resources = {
        "oci_objectstorage_bucket.postgres_backup": bucket_id,
        "oci_objectstorage_object_lifecycle_policy.postgres_backup": f"{bucket_id}/l",
        "oci_identity_dynamic_group.backup_instance": values["dynamic_group_ocid"],
        "oci_identity_policy.postgres_backup": values["policy_ocid"],
    }
    content = "\n".join(
        f"import {{\n  to = {address}\n  id = {json.dumps(resource_id)}\n}}\n"
        for address, resource_id in resources.items()
    )
    args.output.write_text(content)


if __name__ == "__main__":
    main()
