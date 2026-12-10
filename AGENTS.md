# Проект: Sculk Vision (клиентский мод Fabric 1.20.1, yarn mappings)

## Правила работы
- Править код в src/main/java и ресурсы в src/main/resources.
- Локально проект не собирать (слабый ноутбук). Сборка идёт только в GitHub Actions.
- После правок: git add -A, git commit -m "кратко что изменено", git push.
- После push дождаться сборки: gh run watch (или gh run list --limit 1).
- Если сборка упала: gh run view --log-failed, найти строки с "error:", исправить, снова commit и push.
- Повторять, пока сборка не станет зелёной. Логику мода без просьбы не менять.
- Новые миксины обязательно добавлять в src/main/resources/sculkvision.mixins.json.
- Готовый jar лежит в Artifacts запуска (имя sculk-vision). Скачать: gh run download.
EOF 
