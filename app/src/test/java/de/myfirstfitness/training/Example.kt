package de.myfirstfitness.training

import java.time.LocalDate

fun example(today:LocalDate, base:String):String = """
{
  "schemaVersion": 1,
  "proposalId": "demo-${System.currentTimeMillis()}",
  "basePlanId": "$base",
  "sessions": [
    {"id":"ride-$today","date":"$today","time":"17:00","title":"Radfahren","sport":"Radfahren",
     "route":"Hin und zurück","drink":20,"steps":[
     {"name":"Locker einfahren","seconds":600},{"name":"Gleichmäßig fahren","seconds":1500},{"name":"Ausfahren","seconds":600}]},
    {"id":"strength-$today","date":"$today","time":"19:30","title":"Rumpftraining","sport":"Krafttraining",
     "steps":[{"name":"Sit-ups","reps":10},{"name":"Pause","seconds":45},{"name":"Plank","seconds":30}]}
  ]
}
""".trimIndent()
