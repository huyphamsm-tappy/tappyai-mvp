import { SCAM_REPORT_HOTLINE } from '../hotline'

// Scam Shield · official anti-fraud knowledge — ENGLISH translation of the dataset in ./bocongan2026.ts (owner 14/12/2026: an English reader saw Vietnamese only).
//
// 🚨 This is a TRANSLATION by TappyAI, never a replacement. The Vietnamese `official.*` text stays the authoritative record: the UI shows the translation first and the published
// Vietnamese original beneath it, and says so. Nothing here changes what the source says; where a Vietnamese term has no English equivalent it is kept in brackets.
// Keyed by the scenario's OFFICIAL NUMBER (the number printed in the source), so the two files cannot drift apart silently: the dataset test fails when a number is missing here,
// when a list has a different length, or when a translated string still contains Vietnamese letters.

export interface ScenarioEn {
  title: string
  summary: string
  warningSigns: string[]
  commonRequests: string[]
  whatToDo: string[]
  whatNotToDo: string[]
}

const NEVER_SHARE = 'Never give out an OTP code, a password or personal information to someone who calls or messages you, whoever they say they are.'
const REPORT_HOTLINE = `Tell your nearest police station right away, or call ${SCAM_REPORT_HOTLINE.display}, if you think you are being scammed.`

export const SCENARIOS_EN: Record<number, ScenarioEn> = {
  1: {
    title: 'Impersonating a relative in a deepfake video call',
    summary: 'Fake images are used on a video call, with an urgent reason for needing money and a request to transfer it.',
    warningSigns: ['A short video call with a blurry or choppy picture, or one that ends suddenly', 'A relative suddenly needs money urgently and will only take a bank transfer', 'The receiving account is not in the relative’s name'],
    commonRequests: ['Transfer money right now to deal with an emergency', 'Transfer to the account of a “friend” or “partner” of the relative'],
    whatToDo: ['Hang up and call your relative back on the number you have saved', 'Ask something only your relative would know before sending any money', REPORT_HOTLINE],
    whatNotToDo: ['Do not send money just because you “saw their face” on a video', 'Do not transfer to an unknown account, however it is explained'],
  },
  2: {
    title: 'Faking an acquaintance’s voice with DeepVoice',
    summary: 'A voice similar to a relative’s is created, then an urgent situation is staged to borrow money.',
    warningSigns: ['The voice sounds like someone you know but the call comes from an unknown number', 'An emergency (accident, being detained, urgent debt) and you cannot call them back', 'They refuse a video call or to meet in person'],
    commonRequests: ['Send a “temporary loan” immediately', 'Keep it secret and tell nobody else'],
    whatToDo: ['Call the person back on their saved number, or call one of their relatives, to check', 'Agree on a family “password” in advance for emergencies', REPORT_HOTLINE],
    whatNotToDo: ['Do not send money on the strength of a voice', 'Do not go along with a request to “keep it secret”'],
  },
  9: {
    title: 'Silent phone calls',
    summary: 'Calls where nobody speaks, made to collect and analyse voice samples.',
    warningSigns: ['A call from an unknown number where the other end is silent or only asks vague questions', 'Several similar calls in a short time'],
    commonRequests: ['Getting you to talk as much as possible (“Hello? Who is this? Can you hear me?”)'],
    whatToDo: ['Hang up as soon as nobody answers', 'Block the number and tell your mobile operator if it repeats'],
    whatNotToDo: ['Do not hold a long conversation with a silent unknown caller', 'Do not give your name, address or personal details by phone to an unknown number'],
  },
  3: {
    title: 'Impersonating law-enforcement and judicial bodies',
    summary: 'Posing as the Police, the Procuracy or the Court and asking you to transfer money to “verify” yourself.',
    warningSigns: ['A call or message saying you are “linked to a case”, to “money laundering”, or that there is an “arrest warrant”', 'A demand to keep it secret and not tell your family', 'A demand to move money into a “holding account” to prove your innocence'],
    commonRequests: ['Transfer all your money to “verify” it, with a promise to return it', 'Hand over your ID card number, bank account and OTP', 'Install a fake “Ministry of Public Security” app'],
    whatToDo: ['Hang up: the authorities work by written summons delivered in person, never by phone', 'Go to the nearest police station or call 113 to check'],
    whatNotToDo: ['Do not transfer money into any “holding account”', NEVER_SHARE, 'Do not install an app because someone on the phone tells you to'],
  },
  4: {
    title: 'Impersonating bank staff',
    summary: 'Asking for your login name, password, OTP or account details.',
    warningSigns: ['A caller or message claiming to be the bank about a “strange transaction”, a “limit upgrade” or a “locked account”', 'They ask outright for your password or OTP, or send a login link'],
    commonRequests: ['Read out the OTP you just received', 'Log in through a link or website they send', 'Update your details to “unlock” the account'],
    whatToDo: ['Call back the hotline printed on the back of your card or in the official app', 'Only act inside the bank app that you open yourself, never through a link'],
    whatNotToDo: ['A bank never asks for your password or OTP, so never read them out to anyone', 'Do not log in through a link in a message or email'],
  },
  5: {
    title: 'Fake Brandname text messages',
    summary: 'SMS messages whose sender name looks like a bank or a state agency, to deceive you.',
    warningSigns: ['An SMS with a familiar brand name but an odd link or unusual domain', 'Pushy wording: “account locked”, “unusual login”, “refund waiting”'],
    commonRequests: ['Tap the link to “verify” or “unlock”', 'Enter your username, password and OTP on the page it leads to'],
    whatToDo: ['Treat every link in an SMS as suspicious; open the official app or website yourself to check', 'Use Scam Alerts’ URL check before opening a link'],
    whatNotToDo: ['Do not tap a link in an SMS even if the sender name looks official', NEVER_SHARE],
  },
  10: {
    title: 'Impersonating a teacher or school',
    summary: 'A notice that a student has had an accident and money is urgently needed.',
    warningSigns: ['An unknown number says your child is “in emergency care” and hospital fees must be paid now', 'No time to verify; you are pressed to transfer money'],
    commonRequests: ['Transfer hospital fees to a personal account “of the doctor or teacher”'],
    whatToDo: ['Call your child, the homeroom teacher or the school on a number you already have', 'Contact the named hospital directly'],
    whatNotToDo: ['Do not send money before you have spoken to your relative or the school'],
  },
  11: {
    title: 'Impersonating medical staff',
    summary: 'Saying a relative is in emergency care and demanding urgent payment or a transfer.',
    warningSigns: ['A stranger claiming to be a doctor or nurse says a relative has been admitted', 'An urgent request to transfer money to a personal account'],
    commonRequests: ['Send an “advance on hospital fees” immediately'],
    whatToDo: ['Call your relative, or the hospital’s switchboard, to check', 'Hospitals take fees at the counter or into the institution’s account, never a personal one'],
    whatNotToDo: ['Do not transfer money to a personal account in the name of a hospital'],
  },
  12: {
    title: 'Threatening to lock your SIM',
    summary: 'A notice that your subscription must be standardised, upgraded or authenticated.',
    warningSigns: ['A call or message saying your SIM will be “locked” within hours unless you authenticate', 'Instructions to dial a *#… code, send an odd text command, or read out an OTP'],
    commonRequests: ['Read out an OTP', 'Dial a call- or message-forwarding code', 'Provide your ID card number to “standardise” the SIM'],
    whatToDo: ['Update your details only at an operator store or in the operator’s official app', 'Call the operator’s hotline to ask'],
    whatNotToDo: ['Do not dial codes because someone on the phone tells you to', NEVER_SHARE],
  },
  13: {
    title: 'Fake refund programmes',
    summary: 'Posing as a service provider, the tax office or a school to offer a refund.',
    warningSigns: ['You are told of a “refund” of tuition, tax or service fees that you never asked for', 'To receive the money you must tap a link, enter card details or “pay a fee first”'],
    commonRequests: ['A “claim your refund” page that asks for your card details, account no. and OTP', 'Transfer a fee to “activate” the refund'],
    whatToDo: ['Contact that organisation through its official channel and ask whether any refund exists', 'A real refund never needs an OTP or an advance fee'],
    whatNotToDo: ['Do not enter card details on a link you were sent', 'Do not pay any fee in order to “receive” money'],
  },
  17: {
    title: 'Impersonating electricity, water and telecom companies',
    summary: 'A notice of unpaid bills with a request to pay through a link or an account.',
    warningSigns: ['They report an unpaid bill and threaten to cut power, water or internet within hours', 'They send a payment link or a personal account number to pay the bill'],
    commonRequests: ['Transfer the bill to the account they give you', 'Install a “bill lookup” app from an unknown link'],
    whatToDo: ['Look up and pay inside the company’s official app or website', 'Call the customer-care number printed on your bill'],
    whatNotToDo: ['Do not pay through a link in a message', 'Do not transfer to a personal account'],
  },
  18: {
    title: 'Impersonating social insurance, health and labour agencies',
    summary: 'Asking you to update your records in order to steal personal data.',
    warningSigns: ['A request to “update your record”, “sync your ID card” or “claim a benefit” by phone or link', 'They ask for a photo of your ID card, social insurance number or bank account'],
    commonRequests: ['Send photos of both sides of your ID card', 'Install a fake “VssID” or “public services” app from a link', 'Provide an OTP'],
    whatToDo: ['Use only the official app from the App Store or Google Play, or go to the agency in person', 'Call the agency’s hotline to ask'],
    whatNotToDo: ['Do not send photos of identity documents to strangers', 'Do not install apps from a link'],
  },
  22: {
    title: 'Fake traffic-fine notices',
    summary: 'A request to look up violations through a fake link, with instructions to pay the fine online.',
    warningSigns: ['A message or call saying you have a “fine from camera footage”, with a lookup link and pressure to pay now', 'The domain is not that of the traffic police department or the national public services portal'],
    commonRequests: ['Tap the lookup link and enter vehicle, ID card and account details', 'Transfer the fine to a given account'],
    whatToDo: ['Look up fines on the traffic police department’s own website or the national public services portal', 'Pay only through an official channel, after a penalty decision has been issued'],
    whatNotToDo: ['Do not look up or pay fines through a link in a message', NEVER_SHARE],
  },
  14: {
    title: 'Fake collaborator recruitment',
    summary: 'Invitations to do online tasks, then a demand for money to continue or to receive commission.',
    warningSigns: ['“Easy job, high pay”: likes, reviews or fake orders for commission', 'The first tasks pay real money; later ones require a “top-up” to be paid'],
    commonRequests: ['Transfer money to do a task or upgrade your membership', 'Transfer more so that you can “withdraw” your balance'],
    whatToDo: ['Stop as soon as you are asked to put money in to work', 'Keep the transfer receipts and report to the police'],
    whatNotToDo: ['Do not top up to “get paid” or to “withdraw”', 'Do not bring relatives in'],
  },
  15: {
    title: 'High-return investment offers',
    summary: 'Luring people into stocks, crypto or forex with a promise of attractive returns.',
    warningSigns: ['A fixed, very high return promised with “no risk”', 'An unlicensed exchange or app, and an “expert” who befriended you on social media'],
    commonRequests: ['Deposit into the platform through a personal account or a crypto wallet', 'Deposit more to “upgrade the package” or “pay tax” before you can withdraw'],
    whatToDo: ['Check the platform’s or company’s licence with the regulator', 'Invest only through licensed institutions, and distrust any guaranteed-return promise'],
    whatNotToDo: ['Do not send money to an “expert” you only know online', 'Do not deposit more in order to be able to withdraw'],
  },
  16: {
    title: 'Fake investment groups',
    summary: 'You are first allowed to withdraw a small profit to build trust, then pushed to deposit a large sum.',
    warningSigns: ['A busy chat group showing off gains, with a “teacher” calling trades', 'A small profit is withdrawn at first, then withdrawals are blocked once the balance is large'],
    commonRequests: ['Deposit a large sum to “enter a VIP trade”', 'Pay an “insurance fee” or “tax” to withdraw'],
    whatToDo: ['Leave the group and stop depositing; keep every message and transaction record as evidence', REPORT_HOTLINE],
    whatNotToDo: ['Do not treat an early small withdrawal as proof of honesty', 'Do not pay any “fee” to withdraw money'],
  },
  23: {
    title: 'Fake prize notifications',
    summary: 'A notice that you have won a gift or prize money, but you must pay a fee, tax or shipping cost.',
    warningSigns: ['You “won” a promotion you never joined', 'To receive it you must pay a fee or tax first, or give your card details'],
    commonRequests: ['Transfer “shipping” or “income tax” to receive a gift', 'Enter card details or an OTP to “claim the prize”'],
    whatToDo: ['Contact the brand through its official channel and ask about the promotion', 'A real prize never charges you in advance'],
    whatNotToDo: ['Do not pay anything to receive a prize', NEVER_SHARE],
  },
  24: {
    title: 'Romance scams',
    summary: 'A romantic relationship is built online, then step by step you are asked to send money, invest or receive goods for them.',
    warningSigns: ['An online acquaintance moves very fast emotionally and avoids meeting or video calls', 'They start mentioning money trouble, a gift “held at customs”, or an investment opportunity'],
    commonRequests: ['Send money for an urgent matter, or “customs fees” to receive a gift', 'Invest together on a platform they recommend'],
    whatToDo: ['Reverse-search their profile photo and ask for a live video call', 'Tell family or friends before sending any money'],
    whatNotToDo: ['Do not send money to someone you have never met in person', 'Do not receive or forward goods for an online acquaintance'],
  },
  25: {
    title: 'Fake recruiters',
    summary: 'A notice that you got the job, but you must pay for an application file, training or a uniform.',
    warningSigns: ['You are hired without an interview, with unusually high pay', 'You must pay before starting work'],
    commonRequests: ['Transfer an “application fee”, “training fee”, “uniform money” or an “equipment deposit”'],
    whatToDo: ['Verify the job post on the company’s official website or hotline', 'A lawful employer never charges candidates'],
    whatNotToDo: ['Do not pay any fee to get a job', 'Do not send ID card or bank card photos before signing an employment contract'],
  },
  7: {
    title: 'Faking proof of payment',
    summary: 'Fake receipts or transfer screenshots are used to make a seller believe they have been paid.',
    warningSigns: ['A buyer sends a “transferred” screenshot but your account has not received the money', 'They rush you to ship, saying “the bank is processing it”'],
    commonRequests: ['Hand over the goods, or return change, before the money arrives'],
    whatToDo: ['Ship only when the balance in your own banking app has really gone up', 'Turn on balance-change notifications'],
    whatNotToDo: ['Do not trust a screenshot of a receipt', 'Do not “refund the difference” to a buyer before the money is in'],
  },
  21: {
    title: 'Online goods-trading fraud',
    summary: 'Posing as a seller, asking for a deposit first, then cutting contact.',
    warningSigns: ['An unusually low price, a new seller account with little real interaction', 'Only deposit or prepaid transfer accepted, no inspection, no cash on delivery'],
    commonRequests: ['A deposit or full payment before delivery'],
    whatToDo: ['Buy through an e-commerce platform that protects buyers, and choose cash on delivery', 'Check the seller’s reputation before sending money'],
    whatNotToDo: ['Do not pay a deposit to an unknown seller on social media'],
  },
  19: {
    title: 'Fake QR codes',
    summary: 'Leading users to a fake website or payment page, or to download malware.',
    warningSigns: ['A QR code stuck over another, printed loosely at a counter, on a pole or flyer, or sent in a message', 'After scanning, an unfamiliar page asks you to log in or download an app'],
    commonRequests: ['Transfer money using the QR', 'Download an app or log in on the page the QR opens'],
    whatToDo: ['Check the recipient’s name shown in your banking app before confirming', 'Use Scam Alerts’ QR scan to check the link before opening it'],
    whatNotToDo: ['Do not scan a QR code of unknown origin', 'Do not install an app from the page that opens after scanning'],
  },
  20: {
    title: 'Tricking you into installing remote-control apps',
    summary: 'Asking you to install software so that a scammer can access and control your device.',
    warningSigns: ['“Technical support” tells you to install an app to “fix a fault” or “help with a transaction”', 'The app asks for accessibility rights, to read SMS, or to display over other apps'],
    commonRequests: ['Install TeamViewer, AnyDesk or UltraViewer, or an .apk file sent in a message', 'Read out the connection ID or password, or share your screen'],
    whatToDo: ['If you already installed it: turn off the network, uninstall the app and change your banking password from another device', 'Install apps only from the App Store or Google Play'],
    whatNotToDo: ['Do not install software on a stranger’s instructions', 'Do not share your screen while a banking app is open'],
  },
  6: {
    title: 'Spreading fake links',
    summary: 'Links sent by SMS, email or social media to steal data or install malware.',
    warningSigns: ['A shortened link or an unfamiliar domain that imitates a real brand', 'The page asks you to log in, enter an OTP or download a file'],
    commonRequests: ['Log in to your account on the page it leads to', 'Download a “necessary” file or app'],
    whatToDo: ['Use Scam Alerts’ URL check before opening an unfamiliar link', 'Type the official website address yourself instead of tapping a link'],
    whatNotToDo: ['Do not log in through a link you received', 'Do not download files from an unknown link'],
  },
  8: {
    title: 'Taking over social media accounts',
    summary: 'After taking control of an account, the scammer messages friends and family to borrow money.',
    warningSigns: ['A friend urgently asks to borrow money in an unusual way, with a recipient account in a stranger’s name', 'A “vote” or “see photos” link leads to a fake login page'],
    commonRequests: ['Send a “temporary loan” to someone else’s account', 'Log in to Facebook or Zalo on an unfamiliar page'],
    whatToDo: ['Phone the person directly before sending money', 'Turn on two-step verification for your social accounts'],
    whatNotToDo: ['Do not send money just because a message came from a familiar account', 'Do not log in to social media through an unfamiliar link'],
  },
}

export interface GroupEn { label: string; description: string }

/** By the group's official number. */
export const GROUPS_EN: Record<number, GroupEn> = {
  1: {
    label: 'Impersonating state agencies',
    description: 'Scammers pose as the Police, the Procuracy, the Court, banks, schools, hospitals, social insurance offices, electricity or telecom companies, or use fake Brandname text messages, to ask for personal information, OTP codes, account passwords or a money transfer, for reasons such as “verifying information”, “handling a violation”, “paying a bill”, “receiving a refund” or “paying a traffic fine”...',
  },
  2: {
    label: 'AI – Deepfake, DeepVoice',
    description: 'Using artificial intelligence, scammers create fake images, video and voices of relatives, friends or an organisation’s leaders to borrow money or demand urgent transfers. In some cases they also phone to collect voice samples for future impersonation and fraud.',
  },
  3: {
    label: 'Investment and jobs',
    description: 'Scammers post ads for “easy jobs with high pay”, recruit online collaborators, or invite people to invest in stocks, crypto and forex with a promise of attractive returns. At first they let you withdraw to build trust, then lure you into depositing a large sum and take everything.',
  },
  4: {
    label: 'Online buying and selling',
    description: 'A common trick is to use fake transfer receipts, or to pose as a buyer or a seller and demand a deposit first, taking advantage of e-commerce transactions to seize the property of both buyers and sellers.',
  },
  5: {
    label: 'Data theft',
    description: 'Scammers spread fake links, malicious QR codes, apps containing malware or remote-control software to take over social media and bank accounts, collect personal information and carry out further fraud.',
  },
}

export const OFFICIAL_EN = {
  attackerGoals: [
    'Seizing the money in your account',
    'Stealing personal information',
    'Taking control of your devices and accounts',
    'Using your identity to defraud other people',
  ],
  preventionMeasures: [
    'Do not give personal information, passwords or OTP codes to anyone.',
    'Do not transfer money before you have verified exactly who the recipient is.',
    'Do not open unfamiliar links or scan QR codes of unknown origin.',
    'Do not install apps on the instructions of strangers.',
    'Verify information through the official channel of the agency or organisation.',
  ],
  reportAdvice: 'Report right away to the nearest police station or call 113 to get timely help.',
}
