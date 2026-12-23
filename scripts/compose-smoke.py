"""Exercise a disposable Compose stack through the frontend API proxy."""

import argparse
import json
import secrets
import urllib.error
import urllib.request
import uuid


def request(base, path, method="GET", *, body=None, content_type=None, token=None, status=200):
    headers = {}
    if content_type:
        headers["Content-Type"] = content_type
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(base + path, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=30) as response:
            code, data = response.status, response.read()
    except urllib.error.HTTPError as error:
        code, data = error.code, error.read()
    if code != status:
        raise AssertionError(f"{method} {path}: expected {status}, received {code}")
    return data


def json_request(base, path, payload, *, status=200):
    return json.loads(request(
        base, path, "POST", body=json.dumps(payload).encode(),
        content_type="application/json", status=status,
    ))


def register_and_login(base):
    email = f"compose-smoke-{uuid.uuid4().hex}@example.test"
    password = secrets.token_urlsafe(24)
    account = {"email": email, "password": password, "confirmPassword": password}
    user = json_request(base, "/api/auth/register", account, status=201)
    login = json_request(base, "/api/auth/login", {"email": email, "password": password})
    assert login["user"]["id"] == user["id"]
    return user["id"], login["accessToken"]


def multipart(content):
    boundary = uuid.uuid4().hex
    body = (
        f'--{boundary}\r\n'
        'Content-Disposition: form-data; name="file"; filename="smoke.pdf"\r\n'
        'Content-Type: application/pdf\r\n\r\n'
    ).encode() + content + f"\r\n--{boundary}--\r\n".encode()
    return body, f"multipart/form-data; boundary={boundary}"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:3000")
    args = parser.parse_args()
    base = args.url.rstrip("/")
    assert b"<html" in request(base, "/").lower()
    owner, token = register_and_login(base)
    other, other_token = register_and_login(base)

    listing = f"/api/files?ownerId={owner}"
    request(base, listing, status=401)
    request(base, listing, token=other_token, status=403)

    original = b"%PDF-1.4\ncompose-smoke-original\n%%EOF\n"
    body, content_type = multipart(original)
    uploaded = json.loads(request(
        base, listing, "POST", body=body, content_type=content_type, token=token, status=201
    ))
    file_id = uploaded["publicId"]
    detail = f"/api/files/{file_id}"
    content_path = f"{detail}/content?ownerId={owner}"
    assert any(item["publicId"] == file_id for item in json.loads(request(base, listing, token=token)))
    assert json.loads(request(base, detail, token=token))["publicId"] == file_id
    request(base, detail, token=other_token, status=404)
    assert request(base, content_path, token=token) == original

    replacement = b"%PDF-1.4\ncompose-smoke-replacement\n%%EOF\n"
    body, content_type = multipart(replacement)
    updated = json.loads(request(
        base, f"{detail}?ownerId={owner}", "PUT", body=body, content_type=content_type, token=token
    ))
    assert updated["publicId"] == file_id
    assert request(base, content_path, token=token) == replacement
    request(base, f"{detail}?ownerId={owner}", "DELETE", token=token, status=204)
    request(base, detail, token=token, status=404)
    assert not any(item["publicId"] == file_id for item in json.loads(request(base, listing, token=token)))
    assert json.loads(request(base, f"/api/files?ownerId={other}", token=other_token)) == []
    print("Compose smoke passed: proxy, JWT, registration, ownership, upload, list, metadata, download, replace, delete.")


if __name__ == "__main__":
    main()
