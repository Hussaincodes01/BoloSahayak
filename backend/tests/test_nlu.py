from app import nlu
from app.agent.extract import rules
from app.agent.topics import TOPICS


def test_secrets_are_caught():
    assert nlu.contains_secret("mera OTP 482913 hai")
    assert nlu.contains_secret("my pin is 4321")
    assert not nlu.contains_secret("PNR 4521367890")


def test_amount_ignores_pin_codes_time_and_phone_numbers():
    assert nlu.parse_amount("5000 rupaye gaye") == 5000
    assert nlu.parse_amount("paanch hazaar gaye") == 5000
    assert nlu.parse_amount("mera pincode 110025 hai") is None
    assert nlu.parse_amount("raat 10 baje") is None
    assert nlu.parse_amount("9876543210 se call aaya") is None


def test_numbers_and_formats():
    assert nlu.find_pnr("PNR 4521367890") == "452 136 7890"
    assert nlu.find_utr("UTR 412890331172") == "4128  9033  1172"
    assert nlu.find_coach("B2 34") == "B2 · 34"


def test_rules_extract_many_slots_at_once():
    found = rules("kal raat PhonePe se 5000 rupaye gaye SBI account se", TOPICS["Fraud"], {})
    assert found["amount"] == "₹5,000"
    assert found["method"].startswith("UPI")
    assert "bank" in found and "when" in found


def test_route():
    assert nlu.route("UPI se paise kat gaye") == "Fraud"
    assert nlu.route("ole se gehun ki fasal kharab") == "Crop"
    assert nlu.route("train mein AC kaam nahi kar raha") == "Rail"
