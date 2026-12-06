import time

from conftest import H

CASE = {"agent": "Rail", "lang": "hi-IN", "status": "Open", "slots": {"pnr": "452 136 7890"},
        "created_at": int(time.time() * 1000), "device_install_id": "test-install-0001"}


def test_config(client):
    cfg = client.get("/v1/config?lang=hi", headers=H()).json()
    assert {h["number"] for h in cfg["helplines"]} >= {"1930", "14447", "139", "112"}
    assert {a["id"] for a in cfg["agents"]} == {"Fraud", "Crop", "Rail"}


def test_case_lifecycle_and_ownership(client):
    cid = client.post("/v1/cases", json=CASE, headers=H()).json()["id"]
    assert client.patch(f"/v1/cases/{cid}", json=CASE | {"status": "Done"}, headers=H()).status_code == 200
    assert client.get(f"/v1/cases/{cid}", headers=H()).json()["status"] == "Done"
    assert "452 136 7890" in client.post(f"/v1/cases/{cid}/document", json={}, headers=H()).json()["text"]
    # another phone can neither read, change nor delete it
    other = H("other-install-0002")
    assert client.get(f"/v1/cases/{cid}", headers=other).status_code == 404
    assert client.patch(f"/v1/cases/{cid}", json=CASE, headers=other).status_code == 404
    assert client.delete(f"/v1/cases/{cid}", headers=other).status_code == 404
    assert client.delete(f"/v1/cases/{cid}", headers=H()).status_code == 204
    assert client.get(f"/v1/cases/{cid}", headers=H()).status_code == 404


def test_slots_are_encrypted_at_rest(client):
    cid = client.post("/v1/cases", json=CASE, headers=H()).json()["id"]
    raw = client.app.state.services.store  # MemoryStore
    import asyncio

    rec = asyncio.run(raw.get_case(cid))
    assert "452 136 7890" not in str(rec)


def test_missing_install_id_is_rejected(client):
    assert client.post("/v1/cases", json=CASE).status_code == 400
    assert client.post("/v1/cases", json=CASE, headers={"x-install-id": "bad id!"}).status_code == 400


def test_validation_errors_do_not_echo_input(client):
    r = client.post("/v1/cases", json=CASE | {"agent": "Hack", "slots": {"x": "secret-value"}}, headers=H())
    assert r.status_code == 422 and "secret-value" not in r.text


def test_otp_login_profile_logout_delete(client):
    rid = client.post("/v1/auth/otp", json={"phone": "98765 43210"}, headers=H()).json()["request_id"]
    assert client.post("/v1/auth/otp/verify", json={"request_id": rid, "code": "000000"}, headers=H()).status_code == 400
    auth = client.post("/v1/auth/otp/verify", json={"request_id": rid, "code": "123456"}, headers=H()).json()
    token = auth["token"]
    assert auth["user"]["phone"] == "+919876543210"
    # code is single use
    assert client.post("/v1/auth/otp/verify", json={"request_id": rid, "code": "123456"}, headers=H()).status_code == 400
    me = client.post("/v1/me", json={"name": "Ravi", "phone": "+911111111111"}, headers=H(token=token)).json()
    assert me["name"] == "Ravi" and me["phone"] == "+919876543210"  # phone can't be changed by form
    client.post("/v1/cases", json=CASE, headers=H(token=token))
    assert client.post("/v1/me/delete", json={}, headers=H(token=token)).status_code == 204
    assert client.get("/v1/me", headers=H(token=token)).status_code == 401


def test_otp_attempt_limit(client):
    rid = client.post("/v1/auth/otp", json={"phone": "9876543211"}, headers=H()).json()["request_id"]
    codes = [client.post("/v1/auth/otp/verify", json={"request_id": rid, "code": "000000"}, headers=H()).status_code
             for _ in range(6)]
    assert codes[-1] == 429
    r = client.post("/v1/auth/otp/verify", json={"request_id": rid, "code": "123456"}, headers=H())
    assert r.status_code == 400  # burned


def test_report_and_live_token(client):
    assert client.post("/v1/report", json={"text": "x OTP 123456", "reason": "other"}, headers=H()).status_code == 204
    assert client.post("/v1/live-token", json={"lang": "hi-IN", "agent": "Fraud"}, headers=H()).json()["token"]


def test_delete_account_page(client):
    r = client.get("/delete-account")
    assert r.status_code == 200 and "Delete your account" in r.text
