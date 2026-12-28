const {chromium}=require('playwright'),assert=require('node:assert/strict');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
 try{
  const p=await b.newPage({viewport:{width:412,height:830}});
  p.setDefaultTimeout(3500);
  await p.addInitScript(()=>{
   window.calls=[];
   window.Diary={load:()=>'[]',nasStatus:()=>JSON.stringify(window.state),nas:()=>calls.push('credentials'),exportBackup:()=>calls.push('save'),nasMode:mode=>{window.state.mode=mode;nasChanged()},
    importBackup:()=>calls.push('import'),nasImport:()=>calls.push('nasImport'),nasConnect:(...args)=>{calls.push('connect');window.state.configured=true;window.state.verified=true;nasConnectResult(true,'')}};
  });
  await p.route('http://localhost/index.html',r=>r.fulfill({path:process.argv[2]||'assets/index.html'}));
  await p.goto('http://localhost/index.html');
  for(const state of [{configured:false},{configured:true,verified:true,failed:true,message:'NAS 주소를 확인하세요.'},{configured:true,verified:true}]){
   await p.evaluate(s=>{window.state=s;calls.length=0;setTab('settings')},state);
   await p.getByRole('button',{name:'가져오기',exact:true}).click();
   await p.getByRole('button',{name:'내 파일에서 선택'}).click();
   assert.equal(await p.evaluate(()=>calls.at(-1)),'import');
   if(state.configured){
    await p.getByRole('button',{name:'NAS에서 선택'}).click();
    assert.equal(await p.evaluate(()=>calls.at(-1)),'nasImport');
   }
   await p.getByRole('button',{name:'내보내기'}).click();
   assert.equal(await p.evaluate(()=>calls.at(-1)),'save');
   const automatic=p.getByRole('switch',{name:'자동 백업'});
   if(state.configured){
    await automatic.check();assert.ok(await automatic.isChecked());
    await automatic.uncheck();assert.ok(!await automatic.isChecked());
    await p.click('.nasHeading');assert.ok(await p.isVisible('#serverInfo'));
    await p.click('.editNas');assert.equal(await p.evaluate(()=>calls.at(-1)),'credentials');
   }else{
    assert.ok(await automatic.isDisabled());
    assert.ok(await p.getByRole('button',{name:'지금 백업'}).isDisabled());
    await p.click('.nasHeading');await p.fill('#nasUrlInput','https://example.invalid/MyDays/');await p.fill('#nasUserInput','test');await p.fill('#nasPassInput','test');
    await p.getByRole('button',{name:'연결하기'}).click();assert.ok(!await p.isVisible('#nasLogin'));assert.ok(await automatic.isEnabled());
   }
  }
  await p.setViewportSize({width:320,height:460});
  await p.evaluate(()=>{openEditor();openFavoriteDialog()});
  let rect=await p.locator('#favoriteDialog .editorSave').boundingBox();
  assert.ok(rect.height>=50 && rect.y+rect.height<=460);
  await p.click('#favoriteDialog .editorSave');
  assert.ok(!await p.isVisible('#favoriteDialog'));
  console.log('PASS offline ZIP actions, NAS selection, status consistency and pinned Done');
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exit(1)});
