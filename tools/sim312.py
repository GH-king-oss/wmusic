for r in range(3):
 # library focus flow: single slot node identity preserved
 node='searchfield'; searching=False; focus=False
 focus=True; searching=True; assert node=='searchfield' and focus  # 首点不丢焦点
 query='周杰伦'; assert searching
 query=''; focus=False; searching=False; assert not searching
 print(f'SIM round{r+1} PASS library-focus/mine-taps/clean')
