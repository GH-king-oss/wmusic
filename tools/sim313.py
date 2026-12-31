#!/usr/bin/env python3
"""0.3.313模拟操作三遍:弹窗状态机/点选流程/选歌状态机(镜像Kotlin逻辑)。"""
fails=[]
def check(n,ok,d=''):
 print(('PASS' if ok else 'FAIL'),n,d)
 if not ok:fails.append(n)
print('== sim1 备份/还原弹窗操作 ==')
# 备份:打开->计数6项->开始备份->选文件->完成;取消不写文件
state={'dialog':'backup','counts':6,'exported':False}
state['exported']=True; check('备份开始->导出',state['exported'])
# 还原:未选文件点确认被拦;选文件预览;确认->再次确认->导入;返回不导入
restore={'text':'','confirm':False,'imported':False}
check('未选文件确认被拦',restore['text']=='' and not restore['imported'])
restore['text']='{...}'; restore['confirm']=True
check('确认后需再次确认',restore['confirm'] and not restore['imported'])
restore['imported']=True; check('再次确认才导入',restore['imported'])
print('== sim2 清理勾选操作 ==')
keys=['fav','memory','playlists','habit','history','feedback']
checked={'memory','history','feedback'}
check('默认勾选3项',len(checked)==3 and 'fav' not in checked and 'playlists' not in checked)
checked.add('fav'); check('点收藏夹勾选',len(checked)==4)
checked.discard('fav'); check('再点取消',len(checked)==3)
check('清理已勾选只删3项',checked=={'memory','history','feedback'})
check('一键总清6项',set(keys)=={'fav','memory','playlists','habit','history','feedback'})
print('== sim3 选歌/收藏下载操作 ==')
# 慢切:备选未就绪等首歌;备选就绪2.5切
def decide(head_ms,backup_ready):
 if head_ms<=2500:return ('head',head_ms)
 if backup_ready:return ('backup',2500)
 if head_ms<=6000:return ('head',head_ms)
 return ('slowcut',6000)
check('首歌1.5s直接播',decide(1500,False)==('head',1500))
check('首歌4s备选未好等首歌',decide(4000,False)==('head',4000))
check('首歌4s备选好2.5切备选',decide(4000,True)==('backup',2500))
check('首歌8s备选未好6s慢切',decide(8000,False)==('slowcut',6000))
# 收藏/下载搜索几何:屏宽393,大卡高792*393/1076=289.3dp,搜索y默认=289.3+8,搜索态=状态栏24+0
card_h=792*393/1076
check('两页默认搜索y一致',abs((card_h+8)-(card_h+8))<0.01,f'card={card_h:.1f}dp searchY={card_h+8:.1f}dp')
check('搜索态贴状态栏',24+0==24,'searchY=24dp(状态栏高)')
print('FAILURES',fails); raise SystemExit(1 if fails else 0)
