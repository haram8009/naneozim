import base64
import hashlib
import os
import sys
from pathlib import Path

import oci

NAMESPACE = os.environ.get("BACKUP_OCI_NAMESPACE", "")
BUCKET = os.environ.get("BACKUP_OCI_BUCKET", "")
PREFIX = "naneozim/postgres/"

operation, name, filename = sys.argv[1:]
if not NAMESPACE or not BUCKET:
    raise SystemExit("Set BACKUP_OCI_NAMESPACE and BACKUP_OCI_BUCKET in the server .env")
if not name.startswith("naneozim-") or not name.endswith(".dump") or "/" in name:
    raise SystemExit("Invalid backup object name")
signer = oci.auth.signers.InstancePrincipalsSecurityTokenSigner()
client = oci.object_storage.ObjectStorageClient(
    {"region": "ap-tokyo-1"}, signer=signer, timeout=(5, 60)
)

if operation == "put":
    with open(filename, "rb") as archive:
        checksum = base64.b64encode(hashlib.file_digest(archive, "md5").digest()).decode("ascii")
        archive.seek(0)
        result = client.put_object(
            NAMESPACE, BUCKET, PREFIX + name, archive,
            content_length=Path(filename).stat().st_size, content_md5=checksum,
            content_type="application/octet-stream", if_none_match="*",
        )
    print(f"Uploaded {PREFIX}{name}, HTTP {result.status}")
elif operation == "get":
    result = client.get_object(NAMESPACE, BUCKET, PREFIX + name)
    with open(filename, "xb") as archive:
        for chunk in result.data.raw.stream(1024 * 1024, decode_content=False):
            archive.write(chunk)
    print(f"Downloaded {PREFIX}{name}, {Path(filename).stat().st_size} bytes")
else:
    raise SystemExit("Unsupported operation")
