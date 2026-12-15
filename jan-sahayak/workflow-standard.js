/* Jan Sahayak: mandatory nine-step guidance standard.
   Loaded by update-manager.js so every screen using the shared app shell gets the same framework. */
(() => {
  if (document.getElementById("janNineStepStandard")) return;
  const isCivic = /government-work|department|district-offices|office-visit|hospital-patient|scheme-guide|official-directory|state-directory|gram-panchayat|case-guide|documents-tracker/i.test(location.pathname);
  const steps = [
    ["୧. କେଉଁଠୁ ଆରମ୍ଭ କରିବେ?","ସମସ୍ୟା/କାମକୁ ସ୍ପଷ୍ଟ କରନ୍ତୁ; ପ୍ରଥମ ଅଧିକୃତ ସ୍ଥାନ, ପୋର୍ଟାଲ୍ କିମ୍ବା ସୁରକ୍ଷିତ ପଦକ୍ଷେପ ଚିହ୍ନଟ କରନ୍ତୁ।"],
    ["୨. କେଉଁ ଅଫିସ୍ ଓ କାଉଣ୍ଟରକୁ ଯିବେ?","ଠିକ୍ ଅଞ୍ଚଳ/ଅଧିକାରକ୍ଷେତ୍ର, ଅଫିସ୍, ଶାଖା, କାଉଣ୍ଟର କିମ୍ବା ଉପଯୁକ୍ତ ସହାୟତା ମାଧ୍ୟମ ନିଶ୍ଚିତ କରନ୍ତୁ।"],
    ["୩. କାହାକୁ ମିଳିବେ?","ନିର୍ଦ୍ଦିଷ୍ଟ ଅଧିକାରୀ, କର୍ମଚାରୀ, ଦାୟିତ୍ୱପ୍ରାପ୍ତ ବ୍ୟକ୍ତି କିମ୍ବା ଯୋଗ୍ୟ ସହାୟକଙ୍କ ଭୂମିକା ଜାଣନ୍ତୁ।"],
    ["୪. କ’ଣ କହିବେ?","ସମସ୍ୟାକୁ ସଂକ୍ଷେପରେ କହିବା ପାଇଁ ସରଳ ନମୁନା ବାକ୍ୟ/ପ୍ରଶ୍ନ ପ୍ରସ୍ତୁତ କରନ୍ତୁ।"],
    ["୫. କେଉଁ ଦଲିଲ ନେବେ?","ଆବଶ୍ୟକ କାଗଜପତ୍ର, ପୂର୍ବ ରସିଦ/ପ୍ରମାଣ, ଯନ୍ତ୍ର/ତଥ୍ୟ କିମ୍ବା ଅଭ୍ୟାସ ସାମଗ୍ରୀର ଚେକଲିଷ୍ଟ ଯାଞ୍ଚ କରନ୍ତୁ।"],
    ["୬. ଆବେଦନ କିପରି ଦେବେ?","ଫର୍ମ/ପ୍ରକ୍ରିୟା ଠିକ୍ ଭାବେ ପୂରଣ, ଯାଞ୍ଚ ଓ ଦାଖଲ କରନ୍ତୁ; ରସିଦ କିମ୍ବା ପ୍ରମାଣ ରଖନ୍ତୁ।"],
    ["୭. ଆବେଦନ କିପରି ଟ୍ରାକ୍ କରିବେ?","ଆବେଦନ ID, ରସିଦ, ପ୍ରଗତି, ପରବର୍ତ୍ତୀ ତାରିଖ କିମ୍ବା ନିଜ ଅଭ୍ୟାସ ପ୍ରଗତି ନିୟମିତ ଯାଞ୍ଚ କରନ୍ତୁ।"],
    ["୮. କାମ ସମ୍ପୂର୍ଣ୍ଣ ହେଲା କିପରି ଯାଞ୍ଚ କରିବେ?","ଅନ୍ତିମ ଫଳାଫଳ, ସାର୍ଟିଫିକେଟ୍/ଆଦେଶ/ସେବା, ସମାଧାନ କିମ୍ବା ଶିଖିଥିବା ଦକ୍ଷତାକୁ ଯାଞ୍ଚ କରନ୍ତୁ।"],
    ["୯. କାମ ଅଟକିଲେ କେଉଁଠି ଅଭିଯୋଗ କରିବେ?","ଲିଖିତ ଅନୁସରଣ, ଉଚ୍ଚ ଅଧିକାରୀ, ଅଧିକୃତ ଅଭିଯୋଗ/ଅପିଲ୍ ମାର୍ଗ କିମ୍ବା ଯୋଗ୍ୟ ବିଶ୍ୱସ୍ତ ସହାୟତା ନିଅନ୍ତୁ।"]
  ];
  const section=document.createElement("section");
  section.id="janNineStepStandard";
  section.setAttribute("aria-label","ନଅ ପଦକ୍ଷେପ ମାର୍ଗଦର୍ଶନ");
  section.style.cssText="max-width:1120px;margin:14px auto;padding:0 14px;font:inherit;color:#17324b";
  const details=document.createElement("details");
  details.style.cssText="background:#f5faff;border:1px solid #b9d3e8;border-radius:16px;padding:13px 16px";
  const summary=document.createElement("summary");
  summary.style.cssText="font-weight:850;cursor:pointer;color:#164d77";
  summary.textContent="🧭 ସ୍ଥାୟୀ ନିୟମ: ପ୍ରତ୍ୟେକ କାମ / ବିଷୟର ୯ଟି ପଦକ୍ଷେପ";
  const intro=document.createElement("p");
  intro.style.cssText="margin:9px 0;color:#526b80";
  intro.textContent=isCivic?"ଏହି ନଅଟି ପଦକ୍ଷେପରେ କାମର ଆରମ୍ଭରୁ ଅଭିଯୋଗ/ଅପିଲ୍ ପର୍ଯ୍ୟନ୍ତ ଗାଇଡ୍ ଅନୁସରଣ କରନ୍ତୁ।":"ଦକ୍ଷତା, ଅଭ୍ୟାସ ଓ ବାସ୍ତବ ପରିସ୍ଥିତିରେ ଏହି ନଅଟି ପଦକ୍ଷେପକୁ ଅନୁକୂଳ କରନ୍ତୁ—ଅଫିସ୍/ଆବେଦନର ସ୍ଥାନରେ ଉପଯୁକ୍ତ ବ୍ୟକ୍ତି, ସାଧନ, ଅଭ୍ୟାସ ଓ ପ୍ରଗତିକୁ ଧରନ୍ତୁ।";
  const list=document.createElement("ol");list.style.cssText="padding-left:24px;margin:8px 0";
  for(const [heading,body] of steps){const li=document.createElement("li");li.style.cssText="margin:8px 0";const b=document.createElement("b");b.textContent=heading;const p=document.createElement("div");p.style.cssText="color:#526b80;font-size:.94em";p.textContent=body;li.append(b,p);list.append(li)}
  details.append(summary,intro,list);
  const link=document.createElement("a");link.href="all-government-workflows.html";link.textContent="ସମସ୍ତ ସରକାରୀ କାମର ୯-ପଦକ୍ଷେପ ଗାଇଡ୍ ଖୋଲନ୍ତୁ →";link.style.cssText="display:inline-block;margin-top:8px;color:#1769aa;font-weight:800";
  if(!isCivic) link.style.display="none";
  details.append(link);section.append(details);
  const nav=document.querySelector("nav.appnav")||document.querySelector("nav")||document.querySelector("header");
  if(nav&&nav.parentNode)nav.parentNode.insertBefore(section,nav.nextSibling);else document.body.insertBefore(section,document.body.firstChild);
})();