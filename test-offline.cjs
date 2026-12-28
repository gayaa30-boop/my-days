const {chromium}=require('playwright'),assert=require('node:assert/strict');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROMIUM||'/usr/bin/chromium',args:['--no-sandbox']});
 try{
  const p=await b.newPage({viewport:{width:412,height:830}});
  p.setDefaultTimeout(3500);
  await p.addInitScript(()=>{
   window.calls=[];
   window.Diary={load:()=>'[]',nasStatus:()=>JSON.stringify(window.state),nas:()=>calls.push('credentials'),exportBackup:()=>calls.push('save'),nasMode:mode=>{window.state.mode=mode;nasChanged()},
    localJourney:()=>calls.push('journey'),localRestore:()=>calls.push('restore'),nasJourney:()=>calls.push('nasJourney'),nasRestore:()=>calls.push('nasRestore')};
  });
  await p.route('http://localhost/index.html',r=>r.fulfill({path:process.argv[2]||'assets/index.html'}));
  await p.goto('http://localhost/index.html');
  for(const state of [{configured:false},{configured:true,verified:true,failed:true,message:'NAS 주소를 확인하세요.'},{configured:true,verified:true}]){
   await p.evaluate(s=>{window.state=s;calls.length=0;setTab('settings')},state);
   assert.equal(await p.locator('.nasSummary button').count(),1);
   for(const title of ['Journey 가져오기','백업 복원']){
    await p.getByText(title,{exact:true}).first().click();
    await p.click('#sourceChoice button:first-of-type');
   }
   assert.deepEqual(await p.evaluate(()=>calls),['journey','restore']);
   if(state.configured){
    await p.getByText('Journey 가져오기',{exact:true}).first().click();
    await p.click('#remoteChoice');
    assert.equal(await p.evaluate(()=>calls.at(-1)),'nasJourney');
   }
   await p.getByText('백업 설정',{exact:true}).click();
   await p.getByRole('button',{name:'ZIP 백업 저장'}).click();
   assert.equal(await p.evaluate(()=>calls.at(-1)),'save');
   assert.equal(await p.getByText('연결됨',{exact:true}).count(),0);
   if(state.configured){
    const automatic=p.getByRole('switch',{name:'항시'});
    const manual=p.getByRole('switch',{name:'수동'});
    await automatic.check();
    await manual.check();
    assert.ok(!await automatic.isChecked());
    await manual.uncheck();
    assert.ok(!await automatic.isChecked()&&!await manual.isChecked());
    await p.click('.serverRow');
    assert.ok(await p.isVisible('#serverInfo'));
    assert.ok(!await p.evaluate(()=>calls.includes('credentials')));
    await p.click('.editNas');
    assert.equal(await p.evaluate(()=>calls.at(-1)),'credentials');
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
