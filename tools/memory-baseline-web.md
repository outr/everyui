# EveryUI's memory on the web, per unit of each case (MemoryCheck; headless Chrome)

| case | unit | JS heap bytes | DOM heap bytes | DOM nodes | listeners | components | components left | nodes made per tick | aria writes per tick | theme reactions left |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| TextView | view | 3726 | 3486 | 2.0 | 0.0 | 1.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| TextView, ticking | view | 4205 | 3421 | 2.0 | 0.0 | 1.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| Button | button | 12388 | 7691 | 3.0 | 5.0 | 2.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| Button with a rich tip, closed | button | 14382 | 8518 | 5.0 | 7.0 | 2.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| Container | container | 3429 | 2249 | 1.0 | 0.0 | 1.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| ImageView | view | 3792 | 2563 | 2.0 | 0.0 | 1.0 | 0.01 | 0.0 | 0.0 | 0.0 |
| ScrollContainer | scroll | 14740 | 9956 | 4.0 | 1.0 | 3.0 | 0.01 | 0.0 | 0.0 | 0.0 |
| VideoView, playing a clip | video | 48304 | 58486 | 148.0 | 12.0 | 1.0 | 0.13 | 0.0 | 0.0 | 0.0 |
| ScrollContainer of cards | card | 15519 | 15944 | 7.0 | 1.0 | 4.0 | 0.01 | 0.0 | 0.0 | 0.0 |
| VirtualList of 1,000 rows | list | 602696 | 255644 | 107.0 | 7.0 | 81.0 | 0.13 | 0.0 | 0.0 | 0.25 |
| Home of 22 rails of 10 cards, all made | home | 1599714 | 1086768 | 706.0 | 127.0 | 486.0 | 0.25 | 0.0 | 0.0 | 0.0 |
| Home of 22 rails of 10 cards, made near the view | home | 376946 | 215480 | 123.0 | 7.0 | 87.0 | 0.25 | 0.0 | 0.0 | 0.0 |
| DataTable of 100 rows | table | 1037723 | 462690 | 284.0 | 157.0 | 148.0 | 0.13 | 0.0 | 0.0 | 0.75 |
| DataTable of 100 rows in a page | table | 1045416 | 403424 | 328.0 | 178.0 | 88.0 | 0.13 | 0.0 | 0.0 | 0.75 |
| TabGroups | tab group | 94431 | 35575 | 24.0 | 15.0 | 19.0 | 0.05 | 0.0 | 0.0 | 0.1 |
| TabGroups, tabs not shown | hidden tab | 156780 | 50343 | 60.0 | 27.7 | 34.0 | 0.05 | 0.0 | 0.0 | 0.1 |
| Transcript, plain | message | 68042 | 21010 | 18.02 | 2.0 | 13.0 | 0.01 | 0.0 | 0.0 | 0.06 |
| Transcript, Markdown paragraph | message | 70615 | 32892 | 30.02 | 8.0 | 13.0 | 0.01 | 0.0 | 0.0 | 0.06 |
| Transcript, code block of 40 lines | message | 177792 | 429532 | 743.1 | 8.0 | 19.0 | 0.03 | 0.0 | 0.0 | 0.23 |
| Transcript, Markdown table | message | 234510 | 135274 | 100.1 | 5.0 | 49.0 | 0.03 | 0.0 | 0.0 | 0.3 |
| Transcript, tool call folded | message | 68738 | 33301 | 21.0 | 7.0 | 16.0 | 0.01 | 0.0 | 0.0 | 0.06 |
| Transcript, tool call open | message | 93300 | 50456 | 31.0 | 7.0 | 22.0 | 0.01 | 0.0 | 0.0 | 0.12 |
| Transcript, tool call running | message | 84951 | 40301 | 29.0 | 7.0 | 16.0 | 0.03 | 0.0 | 0.0 | 2.3 |
| Transcript in 900 px, plain | message | 4849 | -3 | 0.01 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.03 |
| Transcript, scrolled past and let go, own and others' | message | 8494 | 556 | 0.6 | 0.0 | 0.0 | 0.01 | 0.0 | 0.0 | 0.13 |
| BarChart, 7 days by 3 series | chart | 196592 | 100538 | 64.0 | 9.0 | 25.0 | 0.05 | 0.0 | 0.0 | 0.0 |
| LineChart, 30 days | chart | 260172 | 108153 | 77.0 | 9.0 | 38.0 | 0.05 | 0.0 | 0.0 | 0.0 |
| DonutChart, 5 parts | chart | 212896 | 104556 | 77.0 | 9.0 | 48.0 | 0.05 | 0.0 | 0.0 | 0.0 |
| Heatmap, 7 by 24 | chart | 344072 | 314006 | 246.0 | 9.0 | 38.0 | 0.13 | 0.0 | 0.0 | 0.0 |
| StatTile with a trend | tile | 43048 | 25858 | 16.0 | 0.0 | 8.0 | 0.03 | 0.0 | 0.0 | 0.0 |
| Meter | meter | 28302 | 14204 | 7.0 | 0.0 | 5.0 | 0.03 | 0.0 | 0.0 | 0.0 |
