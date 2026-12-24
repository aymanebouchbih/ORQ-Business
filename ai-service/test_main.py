import unittest
from main import Question, classify


class IntentTest(unittest.TestCase):
    def test_french(self):
        answer = classify(Question(text="Mes dépenses cette semaine ?"))
        self.assertEqual((answer.topic, answer.period), ("expenses", "week"))
        self.assertEqual(classify(Question(text="Quels impayés ?")).topic, "unpaid")

    def test_unknown(self):
        self.assertEqual(classify(Question(text="Supprimer mes clients")).topic, "unknown")
