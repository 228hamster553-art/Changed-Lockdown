'use strict';
const $ = id => document.getElementById(id);
const files = new Map(data.files.map(([name,path,group,title,tags,source]) =>
    [name,{name,path,group,title,tags,source,lines:source.split('\n'),members:[]}]));
const members = data.members.map(([[file,owner,name,sig,kind],start,end,calls]) => {
    const item = {file:files.get(file),owner,name,sig,kind,start,end,calls,used:[],key:owner+'.'+name,id:owner+'.'+name+sig};
    item.file.members.push(item);
    return item;
});
const lookup = new Map(members.map(item => [item.id,item]));
for (const item of members) {
    for (const id of item.calls) lookup.get(id)?.used.push(item);
}
const groups = new Map();
for (const file of files.values()) {
    if (!groups.has(file.group)) groups.set(file.group,[]);
    groups.get(file.group).push(file);
}
const element = (tag,text,cls) => {
    const el = document.createElement(tag);
    if (text !== undefined) el.textContent = text;
    if (cls) el.className = cls;
    return el;
};
function button(text,action,cls='') {
    const el = element('button',text,cls);
    el.onclick = action;
    return el;
}
let timer;
function message(text) {
    $('notice').textContent = text;
    $('notice').hidden = false;
    clearTimeout(timer);
    timer = setTimeout(()=> $('notice').hidden=true,2600);
}
function get(key,fallback) {
    try {return JSON.parse(localStorage.getItem('lockdown.'+key)) ?? fallback;}
    catch {return fallback;}
}
function set(key,value) {
    try {localStorage.setItem('lockdown.'+key,JSON.stringify(value));return true;}
    catch {return false;}
}
const stars = new Set(get('stars',[]));
let favorites=false, current=null, selectedFile=null, activeRoute=null;
$('version').textContent = data.version+'  ·  '+files.size+' файлов';
function memberButton(item,full=false) {
    const el = button('',()=>show(item),'leaf');
    el.dataset.id = item.id;
    el.title = item.key+item.sig+' · '+item.kind;
    el.append(element('span',(stars.has(item.id)?'★ ':'')+(full?item.key:item.name),'symbol'));
    if (item.sig) el.append(element('span',item.sig,'sig'));
    return el;
}
function renderTree() {
    const query=$('query').value.trim().toLowerCase();
    const words=query.split(/\s+/).filter(Boolean);
    const tree=$('tree');
    tree.replaceChildren();
    $('results').hidden=!query&&!favorites;
    if($('results').hidden) return;
    const matches=text=>words.every(word=>text.toLowerCase().includes(word));
    let count=0;
    const exact=new Set();
    function result(title,id,open) {
        count++;
        if(count>100) return;
        const row=button(title,()=>{
            $('results').hidden=true;
            if(find(id)) reveal(id);
            $('query').blur();
            if(open) open();
        },'leaf');
        tree.append(row);
    }
    for(const item of members) {
        if(favorites&&!stars.has(item.id)) continue;
        if(query===item.key.toLowerCase()||query===item.id.toLowerCase()) {
            exact.add(item.id);
            result(item.id,codeId(item),()=>show(item));
        }
    }
    if(!favorites) {
        for(const node of nodes) {
            const route=routes.get(node.id);
            if(node.id.startsWith('method:')||node.id.startsWith('file:')) continue;
            if(matches(node.title+' '+node.notes+' '+(route?.[1].join(' ')||''))) {
                result(node.title,node.id,route?()=>openRoute(...route):null);
            }
        }
        for(const file of files.values()) {
            const name=find(fileId(file))?.title||file.name;
            if(matches([name,file.name,file.tags,file.title,file.group].join(' '))) {
                result(name+' · '+file.title,fileId(file),()=>showFile(file));
            }
        }
    }
    for(const item of members) {
        if(favorites&&!stars.has(item.id)) continue;
        if(exact.has(item.id)) continue;
        const node=find(codeId(item));
        const source=item.file.lines.slice(item.start-1,item.end).join(' ');
        if(matches([node?.title,node?.notes,item.id,item.kind,source].join(' '))) {
            result((stars.has(item.id)?'★ ':'')+item.id,codeId(item),()=>show(item));
        }
    }
    $('count').textContent=count?count+' совпадений'+(count>100?' · первые 100':''):'Ничего не найдено';
}
function routeItems(keys) {
    const items=[];
    for(const key of keys) {
        const choices=members.filter(m=>m.key===key);
        const item=choices.find(m=>items.at(-1)?.calls.includes(m.id))||choices[0];
        if(item) items.push(item);
    }
    return items;
}
function openRoute(name,keys) {
    activeRoute={name,items:routeItems(keys)};
    if (activeRoute.items.length) show(activeRoute.items[0],true);
}
function show(item,keepRoute=false) {
    if (!item) return;
    if (!keepRoute && !activeRoute?.items.includes(item)) activeRoute=null;
    current=item;
    selectedFile=item.file;
    if(!codeMode) switchView(false);
    renderDetail();
}
function showFile(file) {
    selectedFile=file;
    current=null;
    activeRoute=null;
    renderDetail();
}
function copy(text) {
    if (navigator.clipboard) navigator.clipboard.writeText(text).then(()=>message('Скопировано')).catch(()=>fallback());
    else fallback();
    function fallback() {
        const area=element('textarea');
        area.value=text;
        document.body.append(area);
        area.select();
        const ok=document.execCommand('copy');
        area.remove();
        message(ok?'Скопировано':'Выделите текст вручную');
    }
}
function renderDetail() {
    const view=$('detail');
    view.replaceChildren();
    if(!$('source').open) $('source').showModal();
    view.scrollTop=0;
    const file=selectedFile;
    const item=current;
    if (!file) return;
    if (activeRoute) {
        view.append(element('div',activeRoute.name,'muted'));
        const path=element('div',undefined,'route');
        for (const m of activeRoute.items) path.append(button(m.key,()=>show(m,true),m===item?'active':''));
        view.append(path);
    }
    view.append(element('div',file.group+'  /  '+file.name+(item?'  /  '+item.kind:''),'muted small'));
    view.append(element('h2',item?item.id:file.name));
    view.append(element('div',file.title));
    const start=item?.start??1, end=item?.end??file.lines.length;
    const path=data.root+'/'+file.path;
    view.append(element('div',file.path+' · '+start+'–'+end,'path'));
    const tools=element('div',undefined,'toolbar');
    const code=file.lines.slice(start-1,end).join('\n');
    if (item) {
        tools.append(button(stars.has(item.id)?'★ В избранном':'☆ В избранное',()=>{
            if(stars.has(item.id)) stars.delete(item.id);else stars.add(item.id);
            set('stars',[...stars]);renderTree();renderDetail();
        }));
        const node=workspaces.plan.nodes.find(n=>n.id===workspaces.plan.selected);
        const attach=button(node?'Прикрепить к узлу':'+ Задача в плане',()=>attachMember(item),'primary');
        if(node) attach.title=node.title;
        tools.append(attach);
        if(node) tools.append(button('+ Новая задача',()=>{
            switchView(true);
            addNode(null,item.key,[item.id]);
        }));
        const codeNode=find(codeId(item));
        if(codeNode) tools.append(button('Показать в дереве',()=>{
            $('source').close();
            reveal(codeNode.id);
        }));
        if(find(selected)&&selected!==codeId(item)) tools.append(button('Связать с узлом',()=>{
            const target=find(selected);
            if(!target.refs.includes(item.id)){
                checkpoint();
                target.refs=[...target.refs,item.id];
                save();
            }
            $('source').close();
            renderBoard();
        }));
        tools.append(button('Весь файл',()=>showFile(file)));
    }
    tools.append(button('Копировать код',()=>copy(code)),button('Путь и строка',()=>copy(path+':'+start)));
    const link=element('a','Открыть исходник','small');
    link.href=new URL('../'+file.path,location.href);
    link.target='_blank';
    link.style.color='var(--accent)';
    tools.append(link);
    view.append(tools);
    if (item) {
        const links=element('div',undefined,'links');
        for (const [title,items] of [['Вызывает',item.calls.map(id=>lookup.get(id)).filter(Boolean)],['Вызывается из',item.used]]) {
            if (!items.length) continue;
            const col=element('div');
            col.append(element('h3',title));
            for(const m of items) col.append(memberButton(m,true));
            links.append(col);
        }
        if (links.children.length) view.append(links);
    }
    const pre=element('pre');
    file.lines.slice(start-1,end).forEach((line,i)=>{
        const row=element('span');
        row.append(element('i',start+i),document.createTextNode(line));
        pre.append(row);
    });
    view.append(pre);
}
const codeId = item=>'method:'+item.id;
const fileId = file=>'file:'+file.name;
const routes = new Map(data.routes.map(route=>['route:'+route[0],route]));
const defaults = new Map();
function sourceNode(id,title,parent,kind,refs=[],expanded=false) {
    defaults.set(id,{id,title,parent,kind,refs,expanded,notes:'',status:0,x:32,y:32});
}
sourceNode('project','Changed: Lockdown',null,'Проект',[],true);
sourceNode('routes','Механики','project','Раздел');
for(const [id,[name,keys]] of routes) {
    sourceNode(id,name,'routes','Механика',routeItems(keys).map(item=>item.id));
}
for(const [name,list] of groups) {
    const group='group:'+name;
    sourceNode(group,name,'project','Раздел');
    for(const file of list) {
        sourceNode(fileId(file),file.name,group,'Файл');
        for(const item of file.members) {
            sourceNode(codeId(item),item.name+item.sig,fileId(file),item.kind,[item.id]);
        }
    }
}
function loadCode() {
    const edits=new Map(get('codeEdits',[]));
    const list=[];
    for(const [id,original] of defaults) {
        const edit=edits.get(id);
        if(edit!==null) list.push({...original,...edit});
    }
    for(const [id,edit] of edits) {
        if(edit?.id&&!defaults.has(id)) list.push(edit);
    }
    const ids=new Set(list.map(n=>n.id));
    for(const n of list) if(!ids.has(n.parent)) n.parent=null;
    return list;
}
function storeCode() {
    const changes=[];
    const existing=new Set(nodes.map(n=>n.id));
    for(const id of defaults.keys()) if(!existing.has(id)) changes.push([id,null]);
    for(const node of nodes) {
        const base=defaults.get(node.id);
        if(!base) {changes.push([node.id,node]);continue;}
        const edit={};
        for(const field of ['title','parent','notes','expanded','pinned']) {
            if(node[field]!==base[field]) edit[field]=node[field];
        }
        if(node.pinned) {edit.x=node.x;edit.y=node.y;}
        if(node.refs!==base.refs&&JSON.stringify(node.refs)!==JSON.stringify(base.refs)) edit.refs=node.refs;
        if(Object.keys(edit).length) changes.push([node.id,edit]);
    }
    return set('codeEdits',changes);
}
const workspaces={
    code:{nodes:loadCode(),selected:get('codeSelected','project'),history:[]},
    plan:{nodes:get('plan',[]),selected:get('selected',null),history:[]}
};
let codeMode=true;
let {nodes,selected,history:historyStack}=workspaces.code;
function switchView(plan) {
    $('source').close();
    $('results').hidden=true;
    if(plan===codeMode) {
        Object.assign(workspaces[codeMode?'code':'plan'],{nodes,selected});
        codeMode=!plan;
        ({nodes,selected,history:historyStack}=workspaces[plan?'plan':'code']);
    }
    $('codeView').hidden=plan;
    $('statusBox').hidden=!plan;
    $('resetCode').hidden=plan;
    $('import').hidden=$('export').hidden=!plan;
    $('planTab').classList.toggle('active',plan);
    $('codeTab').classList.toggle('active',!plan);
    $('root').textContent=plan?'+ Новая ветка':'+ Ветка';
    $('child').textContent=plan?'+ Дочерний узел':'+ Узел';
    $('empty').textContent=plan?'Создайте ветку и добавьте шаги кнопкой «+».':'Выберите узел. Стрелка раскрывает ветку, двойной щелчок открывает код.';
    $('saved').textContent='';
    $('remove').textContent=codeMode?'Убрать из дерева':'Удалить узел';
    renderBoard();
}
function reveal(id) {
    const node=find(id);
    if(!node) return;
    let parent=find(node.parent);
    while(parent) {
        parent.expanded=true;
        parent=find(parent.parent);
    }
    selected=id;
    save();
    renderBoard();
}
function toggle(node) {
    node.expanded=!node.expanded;
    selected=node.id;
    save();
    renderBoard();
}
function openNode(node) {
    const route=routes.get(node.id);
    const file=files.get(node.id.slice(5));
    const item=lookup.get(node.refs[0]);
    if(route) openRoute(...route);
    else if(node.id.startsWith('file:')&&file) showFile(file);
    else if(item) show(item);
    else if(children(node.id).length) toggle(node);
}
$('resetCode').onclick=()=>{
    if(!confirm('Вернуть исходное дерево кода? Изменения можно вернуть кнопкой «Отменить».')) return;
    checkpoint();
    nodes=[...defaults.values()].map(n=>({...n}));
    selected='project';
    save();
    renderBoard();
};
$('closeSource').onclick=()=>$('source').close();
$('query').oninput=renderTree;
$('query').onfocus=renderTree;
$('query').onkeydown=event=>{
    if(event.key==='Escape') $('results').hidden=true;
    if(event.key==='Enter') $('tree').querySelector('button')?.click();
};
document.addEventListener('pointerdown',event=>{
    if(!event.target.closest('#codeView')) $('results').hidden=true;
});
$('collapse').onclick=()=>{
    for(const node of nodes) node.expanded=node.id==='project';
    selected=find('project')?.id||null;
    save();
    renderBoard();
};
$('starFilter').onclick=()=>{
    favorites=!favorites;
    $('starFilter').textContent=favorites?'★':'☆';
    $('starFilter').classList.toggle('active',favorites);
    renderTree();
};
$('codeTab').onclick=()=>switchView(false);
$('planTab').onclick=()=>switchView(true);
document.addEventListener('keydown',e=>{
    if ((e.ctrlKey||e.metaKey) && e.key.toLowerCase()==='f' && !$('codeView').hidden) {
        e.preventDefault();$('query').focus();$('query').select();
    }
});
const states = ['В планах','В работе','Готово'];
const find = id => nodes.find(n=>n.id===id);
const children = id => nodes.filter(n=>n.parent===id);
function checkpoint() {
    historyStack.push(structuredClone({nodes,selected}));
    if(historyStack.length>30) historyStack.shift();
    $('undo').disabled=false;
}
function save() {
    const ok=codeMode?storeCode():set('plan',nodes);
    $('saved').textContent=ok?'Сохранено локально':'Ошибка сохранения';
    set(codeMode?'codeSelected':'selected',selected);
}
function layout() {
    let row=0;
    const visible=[];
    const branches=new Map();
    for(const node of nodes) {
        if(!branches.has(node.parent)) branches.set(node.parent,[]);
        branches.get(node.parent).push(node);
    }
    function place(node,depth) {
        visible.push(node);
        const list=!codeMode||node.expanded?branches.get(node.id)||[]:[];
        for(const child of list) place(child,depth+1);
        const y=list.length?(list[0].y+list.at(-1).y)/2:32+130*row++;
        if(!node.pinned) {
            node.x=32+depth*270;
            node.y=y;
        }
    }
    for(const root of branches.get(null)||[]) place(root,0);
    const placed=visible.filter(n=>n.pinned);
    if(placed.length) {
        for(const node of visible) {
            if(node.pinned) continue;
            while(placed.some(n=>Math.abs(n.x-node.x)<226&&Math.abs(n.y-node.y)<105)) node.y+=130;
            placed.push(node);
        }
    }
    return visible;
}
function selectNode(id) {
    selected=id;
    set(codeMode?'codeSelected':'selected',id);
    for(const card of $('surface').querySelectorAll('.node')) {
        card.classList.toggle('selected',card.dataset.id===id);
    }
    renderEditor();
}
function addNode(parent=null,title=codeMode?'Новый узел':'Новая задача',refs=[]) {
    checkpoint();
    selected=crypto.randomUUID();
    const node={id:selected,title,parent,refs,notes:'',status:0,x:32,y:32};
    const siblings=children(parent);
    const base=find(parent);
    if(codeMode) {
        node.kind='Заметка';
        if(base) base.expanded=true;
    } else if(base) {
        node.x=base.x+270;
        node.y=siblings.length?Math.max(...siblings.map(n=>n.y))+130:base.y;
    } else if(nodes.length) node.y=Math.max(...nodes.map(n=>n.y))+130;
    if(!codeMode) {
        while(nodes.some(n=>Math.abs(n.x-node.x)<232&&Math.abs(n.y-node.y)<110)) node.y+=130;
    }
    nodes.push(node);
    save();
    renderBoard();
    $('title').focus();
    $('title').select();
}
function attachMember(item) {
    switchView(true);
    const node=find(selected);
    if(!node) return addNode(null,item.key,[item.id]);
    if(!node.refs.includes(item.id)) {
        checkpoint();
        node.refs.push(item.id);
        save();
    }
    renderBoard();
}
function renderEditor() {
    const node=find(selected);
    $('form').hidden=!node;
    $('empty').hidden=!!node;
    $('child').disabled=!node;
    $('undo').disabled=!historyStack.length;
    $('arrange').disabled=!nodes.length;
    if(!node) return;
    $('title').value=node.title;
    $('status').selectedIndex=node.status;
    $('notes').value=node.notes;
    const sourceLink=$('sourceLink');
    sourceLink.replaceChildren();
    if(codeMode) {
        const file=files.get(node.id.slice(5));
        const source=lookup.get(node.refs[0]);
        if(file&&node.id.startsWith('file:')) {
            sourceLink.append(element('p',file.title,'muted'),button('Открыть файл',()=>showFile(file),'primary'));
        } else if(routes.has(node.id)||source) {
            sourceLink.append(button(routes.has(node.id)?'Открыть маршрут':'Открыть код',()=>openNode(node),'primary'));
        }
    }
    const parent=$('parent');
    parent.replaceChildren(new Option('Корневая ветка',''));
    for(const candidate of nodes) {
        if(codeMode && candidate.kind!=='Заметка' && !candidate.expanded && candidate.id!==node.parent &&
            !['Проект','Раздел','Файл','Механика'].includes(candidate.kind)) continue;
        let ancestor=candidate;
        while(ancestor && ancestor!==node) ancestor=find(ancestor.parent);
        if(!ancestor) parent.add(new Option(candidate.title||'Без названия',candidate.id));
    }
    parent.value=node.parent||'';
    const linked=$('linked');
    linked.replaceChildren();
    for(const id of node.refs) {
        const item=lookup.get(id);
        const row=element('div',undefined,'row');
        const link=button(item?.key||id,()=>show(item));
        link.disabled=!item;
        link.title=item?id:'Функция отсутствует в текущей версии';
        const unlink=button('×',()=>{
            checkpoint();
            node.refs=node.refs.filter(ref=>ref!==id);
            save();
            renderBoard();
        });
        unlink.title='Убрать связь';
        row.append(link);
        if(!defaults.has(node.id)||!codeMode||!defaults.get(node.id).refs.includes(id)) row.append(unlink);
        linked.append(row);
    }
}
const svgTag=tag=>document.createElementNS('http://www.w3.org/2000/svg',tag);
let visibleNodes=[];
function drawLines() {
    const surface=$('surface');
    const svg=surface.querySelector('svg');
    const width=Math.max(0,...visibleNodes.map(n=>n.x+250));
    const height=Math.max(0,...visibleNodes.map(n=>n.y+130));
    surface.style.width=width+'px';
    surface.style.height=height+'px';
    svg.setAttribute('width',width);
    svg.setAttribute('height',height);
    svg.replaceChildren();
    for(const node of visibleNodes) {
        const parent=find(node.parent);
        if(!parent) continue;
        const x=parent.x+216,y=parent.y+46, end=node.x, bottom=node.y+46;
        const bend=Math.max(26,(end-x)/2);
        const line=svgTag('path');
        line.setAttribute('d',`M${x} ${y} C${x+bend} ${y} ${end-bend} ${bottom} ${end} ${bottom}`);
        line.setAttribute('fill','none');
        line.setAttribute('stroke','#648492');
        line.setAttribute('stroke-width','2');
        svg.append(line);
    }
}
function cardFor(node) {
    const card=element('div',undefined,'node');
    card.dataset.id=node.id;
    card.dataset.status=node.status;
    if(codeMode) card.dataset.kind=node.kind;
    card.style.left=node.x+'px';
    card.style.top=node.y+'px';
    card.tabIndex=0;
    const row=element('div',undefined,'row');
    const plus=button('+',()=>addNode(node.id));
    plus.title='Добавить дочерний узел';
    row.append(element('span',codeMode?node.kind:states[node.status]));
    const actions=element('div');
    if(codeMode&&children(node.id).length) {
        const expand=button(node.expanded?'−':'▸',()=>toggle(node));
        expand.title=node.expanded?'Свернуть':'Раскрыть';
        actions.append(expand);
    }
    actions.append(plus);
    row.append(actions);
    const ref=lookup.get(node.refs[0]);
    card.append(row,element('strong',node.title||'Без названия'),
        element('div',ref?.key|| (node.refs.length?'Связь недоступна':''),'ref'));
    if(codeMode) {
        card.title=node.title;
        card.ondblclick=e=>{if(!e.target.closest('button')) openNode(node);};
        const hint=card.querySelector('.ref');
        if(!ref && children(node.id).length) hint.textContent=children(node.id).length+' узлов';
        if(ref) hint.textContent=ref.owner+' · '+ref.start;
    }
    card.onkeydown=e=>{
        if(e.target===card && e.key==='Enter') {
            selectNode(node.id);
            if(codeMode) openNode(node);
        }
    };
    card.onpointerdown=e=>{
        if(e.button!==0||e.target.closest('button')) return;
        selectNode(node.id);
        card.setPointerCapture(e.pointerId);
        const x=node.x-e.clientX,y=node.y-e.clientY;
        let moving=false;
        card.onpointermove=event=>{
            const left=Math.max(8,x+event.clientX),top=Math.max(8,y+event.clientY);
            if(!moving) {
                if(Math.hypot(node.x-left,node.y-top)<4) return;
                checkpoint();
                moving=true;
            }
            if(codeMode) node.pinned=true;
            node.x=left;
            node.y=top;
            card.style.left=left+'px';
            card.style.top=top+'px';
            drawLines();
        };
        card.onlostpointercapture=()=>{
            card.onpointermove=null;
            if(moving) save();
        };
    };
    return card;
}
function renderBoard() {
    const surface=$('surface');
    visibleNodes=codeMode?layout():nodes;
    surface.replaceChildren(svgTag('svg'),...visibleNodes.map(cardFor));
    drawLines();
    selectNode(visibleNodes.some(n=>n.id===selected)?selected:null);
    surface.querySelector('.selected')?.scrollIntoView({block:'nearest',inline:'nearest'});
}
$('board').onclick=e=>{
    if(e.target===$('surface')||e.target===$('board')) selectNode(null);
};
$('root').onclick=()=>addNode();
$('child').onclick=()=>addNode(selected);
$('arrange').onclick=()=>{
    checkpoint();
    for(const node of nodes) delete node.pinned;
    layout();
    save();
    renderBoard();
};
$('undo').onclick=()=>{
    if(!historyStack.length) return;
    ({nodes,selected}=historyStack.pop());
    save();
    renderBoard();
};
$('attach').onclick=()=>{
    if(!codeMode) switchView(false);
    $('query').focus();
    $('query').select();
};
$('remove').onclick=()=>{
    const node=find(selected);
    checkpoint();
    for(const child of children(selected)) child.parent=node.parent;
    nodes=nodes.filter(n=>n!==node);
    selected=node.parent;
    save();
    renderBoard();
};
$('remove').title='Дочерние узлы перейдут к родителю';
for(const id of ['title','notes']) {
    const field=$(id);
    let editing=false;
    field.onblur=()=>editing=false;
    field.oninput=()=>{
        if(!editing) checkpoint();
        editing=true;
        const node=find(selected);
        node[id]=field.value;
        if(id==='title') $('surface').querySelector('.selected strong').textContent=node.title||'Без названия';
        save();
    };
}
$('status').onchange=()=>{
    checkpoint();
    find(selected).status=$('status').selectedIndex;
    save();
    renderBoard();
};
$('parent').onchange=()=>{
    checkpoint();
    const node=find(selected);
    node.parent=$('parent').value||null;
    delete node.pinned;
    if(codeMode&&node.parent) {
        let parent=find(node.parent);
        while(parent) {
            parent.expanded=true;
            parent=find(parent.parent);
        }
    }
    layout();
    save();
    renderBoard();
};
document.addEventListener('keydown',e=>{
    if(!$('source').open && (e.ctrlKey||e.metaKey) && e.key.toLowerCase()==='z' &&
        !e.target.matches('input,textarea')) {
        e.preventDefault();
        $('undo').click();
    }
});
$('export').onclick=()=>{
    const link=element('a');
    link.download='Lockdown-plan.json';
    link.href=URL.createObjectURL(new Blob([JSON.stringify({version:1,nodes},null,2)],{type:'application/json'}));
    link.click();
    setTimeout(()=>URL.revokeObjectURL(link.href),1000);
};
function parsePlan(text) {
    const plan=JSON.parse(text);
    if(plan.version!==1||!Array.isArray(plan.nodes)) throw Error();
    const map=new Map();
    for(const n of plan.nodes) {
        if(typeof n.id!=='string'||!n.id||map.has(n.id)||typeof n.title!=='string'||
            typeof n.notes!=='string'||![0,1,2].includes(n.status)||
            ![n.x,n.y].every(v=>Number.isFinite(v)&&v>=0&&v<1000000)||
            !Array.isArray(n.refs)||!n.refs.every(ref=>typeof ref==='string')) throw Error();
        map.set(n.id,n);
    }
    for(const node of plan.nodes) {
        const seen=new Set();
        let cursor=node;
        while(cursor.parent!==null) {
            if(seen.has(cursor)||!map.has(cursor.parent)) throw Error();
            seen.add(cursor);
            cursor=map.get(cursor.parent);
        }
    }
    return plan.nodes;
}
$('import').onclick=()=>$('file').click();
$('file').onchange=async e=>{
    const file=e.target.files[0];
    if(!file) return;
    e.target.value='';
    let imported;
    try {imported=parsePlan(await file.text());}
    catch {return message('Некорректный файл плана');}
    if(nodes.length&&!confirm('Заменить текущий план? Отменить замену можно кнопкой «Отменить».')) return;
    checkpoint();
    nodes=imported;
    selected=nodes[0]?.id||null;
    save();
    renderBoard();
};
switchView(false);
